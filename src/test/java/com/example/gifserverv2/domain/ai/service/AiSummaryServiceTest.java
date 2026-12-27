package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.service.AiSummaryPersistenceService.JapaneseSummaryContext;
import com.example.gifserverv2.domain.ai.service.AiSummaryPersistenceService.SummaryContext;
import com.example.gifserverv2.global.ai.OpenAiService;
import com.example.gifserverv2.global.i18n.Language;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AiSummaryServiceTest {

    private static final Long PROJECT_ID = 1L;
    private static final String SUMMARY = "GIF는 아이디어 페스티벌 운영 플랫폼이다.";
    private static final String SUMMARY_JA = "GIFはアイデアフェスティバル運営プラットフォームです。";

    @Mock AiSummaryPersistenceService persistenceService;
    @Mock OpenAiService openAiService;
    @Mock AiTranslationService translationService;
    AiSummaryService service;
    MutableClock clock = new MutableClock(Instant.parse("2026-12-27T00:00:00Z"));

    @BeforeEach
    void setUp() {
        service = new AiSummaryService(persistenceService, openAiService, translationService, clock);
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(SummaryContext.cached(SUMMARY));
    }

    @Test
    void 한국어_요약은_번역하지_않는다() {
        assertThat(service.summarizeProject(PROJECT_ID, Language.KO)).isEqualTo(SUMMARY);

        verify(translationService, never()).translateToJapanese(any(), any());
    }

    @Test
    void 저장된_일본어_요약이_있으면_다시_번역하지_않는다() {
        given(persistenceService.loadProjectJapaneseSummaryContext(PROJECT_ID))
                .willReturn(new JapaneseSummaryContext(SUMMARY_JA, "GIF", "VOID"));

        assertThat(service.summarizeProject(PROJECT_ID, Language.JA)).isEqualTo(SUMMARY_JA);

        verify(translationService, never()).translateToJapanese(any(), any());
        verify(openAiService, never()).summarize(anyString());
    }

    @Test
    void 일본어_요약이_없으면_한국어_요약을_번역해_저장한다() {
        given(persistenceService.loadProjectJapaneseSummaryContext(PROJECT_ID))
                .willReturn(new JapaneseSummaryContext(null, "GIF", "VOID"));
        given(translationService.translateToJapanese(SUMMARY, List.of("GIF", "VOID"))).willReturn(SUMMARY_JA);

        assertThat(service.summarizeProject(PROJECT_ID, Language.JA)).isEqualTo(SUMMARY_JA);

        verify(persistenceService).saveProjectSummaryJa(PROJECT_ID, SUMMARY, SUMMARY_JA);
    }

    @Test
    void 번역에_실패하면_한국어_요약을_준다() {
        given(persistenceService.loadProjectJapaneseSummaryContext(PROJECT_ID))
                .willReturn(new JapaneseSummaryContext(null, "GIF", "VOID"));
        given(translationService.translateToJapanese(any(), any())).willThrow(new ResourceAccessException("timeout"));

        assertThat(service.summarizeProject(PROJECT_ID, Language.JA)).isEqualTo(SUMMARY);

        verify(persistenceService, never()).saveProjectSummaryJa(any(), any(), any());
    }

    @Test
    void 저장된_요약이_없으면_AI로_만들어_저장한다() {
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(new SummaryContext(null, "prompt"));
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.summarize("prompt")).willReturn(" " + SUMMARY + "\n");

        assertThat(service.summarizeProject(PROJECT_ID, Language.KO)).isEqualTo(SUMMARY);

        verify(persistenceService).saveProjectSummary(PROJECT_ID, SUMMARY);
    }

    @Test
    void AI가_설정되지_않았으면_503을_던진다() {
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(new SummaryContext(null, "prompt"));
        given(openAiService.isConfigured()).willReturn(false);

        assertThatThrownBy(() -> service.summarizeProject(PROJECT_ID, Language.KO))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

        verify(openAiService, never()).summarize(anyString());
    }

    @Test
    void AI_호출에_실패하면_502를_던지고_저장하지_않는다() {
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(new SummaryContext(null, "prompt"));
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.summarize("prompt")).willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.summarizeProject(PROJECT_ID, Language.KO))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);

        verify(persistenceService, never()).saveProjectSummary(any(), any());
    }

    @Test
    void AI_응답이_비어_있으면_502를_던진다() {
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(new SummaryContext(null, "prompt"));
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.summarize("prompt")).willReturn(" ");

        assertThatThrownBy(() -> service.summarizeProject(PROJECT_ID, Language.KO))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);

        verify(persistenceService, never()).saveProjectSummary(any(), any());
    }

    @Test
    void 실패_직후에는_AI를_다시_부르지_않고_쿨다운이_지나면_다시_부른다() {
        given(persistenceService.loadProjectContext(PROJECT_ID)).willReturn(new SummaryContext(null, "prompt"));
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.summarize("prompt")).willThrow(new ResourceAccessException("timeout")).willReturn(SUMMARY);

        assertThatThrownBy(() -> service.summarizeProject(PROJECT_ID, Language.KO)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.summarizeProject(PROJECT_ID, Language.KO))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.BAD_GATEWAY);
        verify(openAiService, times(1)).summarize("prompt");

        clock.advance(Duration.ofSeconds(31));

        assertThat(service.summarizeProject(PROJECT_ID, Language.KO)).isEqualTo(SUMMARY);
        verify(openAiService, times(2)).summarize("prompt");
    }

    @Test
    void 잠금을_기다리는_사이_다른_요청이_저장했으면_AI를_부르지_않는다() {
        given(persistenceService.loadProjectContext(PROJECT_ID))
                .willReturn(new SummaryContext(null, "prompt"), SummaryContext.cached(SUMMARY));
        given(openAiService.isConfigured()).willReturn(true);

        assertThat(service.summarizeProject(PROJECT_ID, Language.KO)).isEqualTo(SUMMARY);

        verify(openAiService, never()).summarize(anyString());
    }

    static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("Asia/Seoul");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
