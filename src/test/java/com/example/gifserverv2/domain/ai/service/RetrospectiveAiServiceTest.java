package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.dto.request.RetrospectiveAiRequest;
import com.example.gifserverv2.domain.ai.dto.response.RetrospectiveAiResponse;
import com.example.gifserverv2.domain.ai.dto.response.RetrospectiveStructureResponse;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.global.ai.OpenAiService;
import com.example.gifserverv2.global.ai.OpenAiService.ChatResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RetrospectiveAiServiceTest {

    private static final String CONTENT = "로그인 토큰이 만료되면 새로고침해도 다시 로그인 화면으로 돌아가는 문제가 있었다.";
    private static final String TITLE = "로그인 토큰 갱신 문제 해결";
    private static final String STRUCTURE_JSON =
            "{\"sections\": [\"문제 상황\", \"해결 과정\"], \"content\": \"## 문제 상황\\n내용\"}";
    private static final String OTHER_STRUCTURE_JSON =
            "{\"sections\": [\"새 목차\"], \"content\": \"## 새 목차\\n새 내용\"}";

    @Mock OpenAiService openAiService;
    @Mock AiUsageLimiter usageLimiter;
    RetrospectiveAiService service;

    @BeforeEach
    void setUp() {
        RetrospectiveAiResultCache cache = new RetrospectiveAiResultCache(
                Clock.fixed(Instant.parse("2026-11-06T03:00:00Z"), ZoneId.of("Asia/Seoul")));
        service = new RetrospectiveAiService(openAiService, usageLimiter, new ObjectMapper(), cache);
    }

    private static RetrospectiveAiRequest request(String content) {
        return request(TITLE, RetrospectiveCategory.TROUBLESHOOTING, content, null);
    }

    private static RetrospectiveAiRequest request(String content, Boolean regenerate) {
        return request(TITLE, RetrospectiveCategory.TROUBLESHOOTING, content, regenerate);
    }

    private static RetrospectiveAiRequest request(String title, RetrospectiveCategory category, String content,
                                                  Boolean regenerate) {
        return new RetrospectiveAiRequest(title, category, content, regenerate);
    }

    private void givenTextResults(String first, String... rest) {
        ChatResult[] others = new ChatResult[rest.length];
        for (int i = 0; i < rest.length; i++) {
            others[i] = new ChatResult(rest[i], false);
        }
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willReturn(new ChatResult(first, false), others);
    }

    private void verifyGenerated(int count) {
        verify(openAiService, times(count)).generate(anyString(), anyString(), anyInt(), anyBoolean());
        verify(usageLimiter, times(count)).acquire(1L);
    }

    private static HttpStatus statusOf(Throwable e) {
        return HttpStatus.valueOf(((ResponseStatusException) e).getStatusCode().value());
    }

    @Test
    void 다듬기는_카테고리_제목_본문을_담아_요청하고_결과를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(false)))
                .willReturn(new ChatResult("다듬은 본문", false));

        assertThat(service.polish(1L, request(CONTENT)).content()).isEqualTo("다듬은 본문");

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAiService).generate(anyString(), userPrompt.capture(), anyInt(), eq(false));
        assertThat(userPrompt.getValue())
                .contains("트러블슈팅", "로그인 토큰 갱신 문제 해결", "<retrospective>\n" + CONTENT + "\n</retrospective>");
        verify(usageLimiter).acquire(1L);
    }

    @Test
    void 결과_전체를_감싼_코드_블록은_벗겨낸다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willReturn(new ChatResult("```markdown\n## 문제\n내용\n```", false));

        assertThat(service.toPortfolio(1L, request(CONTENT)).content()).isEqualTo("## 문제\n내용");
    }

    @Test
    void 본문이_짧으면_400이고_OpenAI를_호출하지_않는다() {
        assertThatThrownBy(() -> service.polish(1L, request("  짧은 글  ")))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessageContaining("20자 이상");
        assertThatThrownBy(() -> service.toPortfolio(1L, request(null)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(usageLimiter, never()).acquire(anyLong());
        verify(openAiService, never()).generate(anyString(), anyString(), anyInt(), anyBoolean());
    }

    @Test
    void 구조_추천은_본문이_없어도_목차와_템플릿을_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult(
                        "{\"sections\": [\"문제 상황\", \" 원인 분석 \", \"\"], \"content\": \"## 문제 상황\\n> 어떤 문제였나요?\"}",
                        false));

        RetrospectiveStructureResponse response = service.recommendStructure(1L, request(""));

        assertThat(response.sections()).containsExactly("문제 상황", "원인 분석");
        assertThat(response.content()).isEqualTo("## 문제 상황\n> 어떤 문제였나요?");
    }

    @Test
    void 구조_추천_응답이_JSON이_아니면_502이고_사용_횟수를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult("목차는 다음과 같습니다", false));

        assertThatThrownBy(() -> service.recommendStructure(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(usageLimiter).release(1L);
    }

    @Test
    void 구조_추천_목차가_모두_비어_있으면_502이고_사용_횟수를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult("{\"sections\": [null, \" \"], \"content\": \"## 문제 상황\"}", false));

        assertThatThrownBy(() -> service.recommendStructure(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(usageLimiter).release(1L);
    }

    @Test
    void OpenAI_호출이_실패하면_502이고_사용_횟수를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.polish(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        verify(usageLimiter).release(1L);
    }

    @Test
    void 결과가_길이_제한에_잘리면_400이고_사용_횟수를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willReturn(new ChatResult("중간에 끊긴 글", true));

        assertThatThrownBy(() -> service.polish(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(usageLimiter).release(1L);
    }

    @Test
    void API_키가_없으면_503() {
        given(openAiService.isConfigured()).willReturn(false);

        assertThatThrownBy(() -> service.polish(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(usageLimiter, never()).acquire(anyLong());
    }

    @Test
    void 다듬기를_같은_입력으로_다시_요청하면_횟수_차감_없이_저장된_결과를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("다듬은 본문");

        RetrospectiveAiResponse first = service.polish(1L, request(CONTENT));
        RetrospectiveAiResponse second = service.polish(1L, request(CONTENT, false));

        assertThat(first.cached()).isFalse();
        assertThat(second.cached()).isTrue();
        assertThat(second.content()).isEqualTo("다듬은 본문");
        verifyGenerated(1);
        verify(openAiService, times(1)).isConfigured();
    }

    @Test
    void 포트폴리오_변환을_같은_입력으로_다시_요청하면_저장된_결과를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("## 문제\n포트폴리오");

        service.toPortfolio(1L, request(CONTENT));
        RetrospectiveAiResponse second = service.toPortfolio(1L, request(CONTENT));

        assertThat(second.cached()).isTrue();
        assertThat(second.content()).isEqualTo("## 문제\n포트폴리오");
        verifyGenerated(1);
    }

    @Test
    void 구조_추천을_같은_입력으로_다시_요청하면_저장된_결과를_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults(STRUCTURE_JSON);

        RetrospectiveStructureResponse first = service.recommendStructure(1L, request(""));
        RetrospectiveStructureResponse second = service.recommendStructure(1L, request(""));

        assertThat(first.cached()).isFalse();
        assertThat(second.cached()).isTrue();
        assertThat(second.sections()).containsExactly("문제 상황", "해결 과정");
        assertThat(second.content()).isEqualTo("## 문제 상황\n내용");
        verifyGenerated(1);
    }

    @Test
    void regenerate면_저장된_결과를_무시하고_새로_만들어_교체한다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("첫 결과", "새 결과");

        service.polish(1L, request(CONTENT));
        RetrospectiveAiResponse regenerated = service.polish(1L, request(CONTENT, true));
        RetrospectiveAiResponse after = service.polish(1L, request(CONTENT));

        assertThat(regenerated.cached()).isFalse();
        assertThat(regenerated.content()).isEqualTo("새 결과");
        assertThat(after.cached()).isTrue();
        assertThat(after.content()).isEqualTo("새 결과");
        verifyGenerated(2);
    }

    @Test
    void 포트폴리오_변환도_regenerate면_새로_만들어_교체한다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("첫 포트폴리오", "새 포트폴리오");

        service.toPortfolio(1L, request(CONTENT));
        RetrospectiveAiResponse regenerated = service.toPortfolio(1L, request(CONTENT, true));
        RetrospectiveAiResponse after = service.toPortfolio(1L, request(CONTENT));

        assertThat(regenerated.cached()).isFalse();
        assertThat(after.cached()).isTrue();
        assertThat(after.content()).isEqualTo("새 포트폴리오");
        verifyGenerated(2);
    }

    @Test
    void 구조_추천도_regenerate면_새로_만들어_교체한다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults(STRUCTURE_JSON, OTHER_STRUCTURE_JSON);

        service.recommendStructure(1L, request(CONTENT));
        RetrospectiveStructureResponse regenerated = service.recommendStructure(1L, request(CONTENT, true));
        RetrospectiveStructureResponse after = service.recommendStructure(1L, request(CONTENT));

        assertThat(regenerated.cached()).isFalse();
        assertThat(regenerated.sections()).containsExactly("새 목차");
        assertThat(after.cached()).isTrue();
        assertThat(after.sections()).containsExactly("새 목차");
        verifyGenerated(2);
    }

    @Test
    void 제목_카테고리_본문이_하나라도_다르면_새로_만든다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("결과");

        service.polish(1L, request(TITLE, RetrospectiveCategory.TROUBLESHOOTING, CONTENT, null));
        service.polish(1L, request(TITLE + " 2", RetrospectiveCategory.TROUBLESHOOTING, CONTENT, null));
        service.polish(1L, request(TITLE + " 2", RetrospectiveCategory.REFACTORING, CONTENT, null));
        RetrospectiveAiResponse last = service.polish(1L, request(TITLE + " 2", RetrospectiveCategory.REFACTORING, CONTENT + " 추가", null));

        assertThat(last.cached()).isFalse();
        verifyGenerated(4);
    }

    @Test
    void AI에_보내는_내용이_같으면_앞뒤_공백과_빈_제목_차이는_같은_입력으로_본다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("결과");

        service.polish(1L, request(TITLE, RetrospectiveCategory.TROUBLESHOOTING, CONTENT, null));
        RetrospectiveAiResponse padded = service.polish(1L, request(" " + TITLE + " ", RetrospectiveCategory.TROUBLESHOOTING, CONTENT + "\n", null));
        service.polish(1L, request(null, RetrospectiveCategory.TROUBLESHOOTING, CONTENT, null));
        RetrospectiveAiResponse blankTitle = service.polish(1L, request("  ", RetrospectiveCategory.TROUBLESHOOTING, CONTENT, null));

        assertThat(padded.cached()).isTrue();
        assertThat(blankTitle.cached()).isTrue();
        verifyGenerated(2);
    }

    @Test
    void 구조_추천은_본문_null과_빈_문자열을_같은_입력으로_본다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults(STRUCTURE_JSON);

        service.recommendStructure(1L, request(null));
        RetrospectiveStructureResponse second = service.recommendStructure(1L, request(""));

        assertThat(second.cached()).isTrue();
        verifyGenerated(1);
    }

    @Test
    void 다듬기_결과를_같은_입력의_포트폴리오_변환에_쓰지_않는다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("다듬은 본문", "포트폴리오 본문");

        service.polish(1L, request(CONTENT));
        RetrospectiveAiResponse portfolio = service.toPortfolio(1L, request(CONTENT));

        assertThat(portfolio.cached()).isFalse();
        assertThat(portfolio.content()).isEqualTo("포트폴리오 본문");
        verifyGenerated(2);
    }

    @Test
    void 저장된_결과가_있으면_오늘_횟수를_다_써도_200이고_설정_확인과_차감을_하지_않는다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("다듬은 본문");
        service.polish(1L, request(CONTENT));

        lenient().doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "한도 초과"))
                .when(usageLimiter).acquire(1L);
        RetrospectiveAiResponse cached = service.polish(1L, request(CONTENT));

        assertThat(cached.cached()).isTrue();
        assertThat(cached.content()).isEqualTo("다듬은 본문");
        verify(usageLimiter, times(1)).acquire(1L);
        verify(usageLimiter, never()).release(anyLong());
        verify(openAiService, times(1)).isConfigured();
    }

    @Test
    void OpenAI_실패나_잘림은_저장하지_않아_같은_입력이면_다시_호출한다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(new ChatResult("중간에 끊긴 글", true))
                .willReturn(new ChatResult("다듬은 본문", false));

        assertThatThrownBy(() -> service.polish(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> service.polish(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        RetrospectiveAiResponse third = service.polish(1L, request(CONTENT));

        assertThat(third.cached()).isFalse();
        verifyGenerated(3);
    }

    @Test
    void 구조_추천_파싱_실패는_저장하지_않아_같은_입력이면_다시_호출한다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("목차는 다음과 같습니다", STRUCTURE_JSON);

        assertThatThrownBy(() -> service.recommendStructure(1L, request(CONTENT)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        RetrospectiveStructureResponse second = service.recommendStructure(1L, request(CONTENT));

        assertThat(second.cached()).isFalse();
        verifyGenerated(2);
    }

    @Test
    void regenerate가_실패하면_이전_결과가_남아_다음_요청에서_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willReturn(new ChatResult("첫 결과", false))
                .willThrow(new ResourceAccessException("timeout"));

        service.polish(1L, request(CONTENT));
        assertThatThrownBy(() -> service.polish(1L, request(CONTENT, true)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        RetrospectiveAiResponse after = service.polish(1L, request(CONTENT));

        assertThat(after.cached()).isTrue();
        assertThat(after.content()).isEqualTo("첫 결과");
        verifyGenerated(2);
    }

    @Test
    void 본문이_짧으면_저장된_결과가_있어도_400이_먼저_난다() {
        given(openAiService.isConfigured()).willReturn(true);
        givenTextResults("다듬은 본문", "포트폴리오 본문");
        service.polish(1L, request(CONTENT));
        service.toPortfolio(1L, request(CONTENT));

        assertThatThrownBy(() -> service.polish(1L, request("짧은 글")))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.toPortfolio(1L, request(null)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyGenerated(2);
    }
}
