package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.ai.service.AiTranslationService.NameToTransliterate;
import com.example.gifserverv2.domain.project.entity.NameTranslationKind;
import com.example.gifserverv2.global.ai.OpenAiService;
import com.example.gifserverv2.global.ai.OpenAiService.ChatResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AiTranslationServiceTest {

    @Mock OpenAiService openAiService;
    AiTranslationService service;

    @BeforeEach
    void setUp() {
        service = new AiTranslationService(openAiService, new ObjectMapper());
    }

    @Test
    void 그대로_둘_고유명사와_원문을_담아_요청하고_번역문을_돌려준다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(false)))
                .willReturn(new ChatResult("  GIFは運営プラットフォームです。\n", false));

        assertThat(service.translateToJapanese("GIF는 운영 플랫폼입니다.", List.of("GIF", "VOID")))
                .isEqualTo("GIFは運営プラットフォームです。");

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAiService).generate(systemPrompt.capture(), userPrompt.capture(), anyInt(), eq(false));
        assertThat(systemPrompt.getValue()).contains("です・ます", "줄바꿈", "마크다운", "가타카나");
        assertThat(userPrompt.getValue())
                .contains("<keep>\nGIF\nVOID\n</keep>")
                .contains("<text>\nGIF는 운영 플랫폼입니다.\n</text>");
    }

    @Test
    void 번역_규칙에_입력_틀을_출력하지_말라는_규칙이_있다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(false)))
                .willReturn(new ChatResult("GIFです。", false));

        service.translateToJapanese("GIF입니다.", List.of("GIF"));

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAiService).generate(systemPrompt.capture(), anyString(), anyInt(), eq(false));
        assertThat(systemPrompt.getValue()).contains("<keep>·<text> 태그와 <keep> 블록은 출력하지 않는다");
    }

    @Test
    void 입력_틀이_붙은_번역은_keep_블록과_text_태그를_지운다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(false)))
                .willReturn(new ChatResult("<keep>\nタケバワットション\n콩순이のリズム教室\n</keep>\n\n<text>\nタケバワットションは、学校の寮です。\n\n- 項目\n</text>\n", false));

        assertThat(service.translateToJapanese("탁배왓숑은 학교 기숙사입니다.\n\n- 항목", List.of("탁배왓숑")))
                .isEqualTo("タケバワットションは、学校の寮です。\n\n- 項目");
    }

    @Test
    void 입력_틀은_한쪽만_남아도_지운다() {
        assertThat(AiTranslationService.stripInputWrapper("<text>\n本文です。")).isEqualTo("本文です。");
        assertThat(AiTranslationService.stripInputWrapper("本文です。\n</text>")).isEqualTo("本文です。");
        assertThat(AiTranslationService.stripInputWrapper("<keep>\r\nGIF\r\n</keep>\r\n本文です。")).isEqualTo("本文です。");
    }

    @Test
    void keep_블록이_줄바꿈_없이_시작하거나_한_줄이어도_지운다() {
        assertThat(AiTranslationService.stripInputWrapper("<keep>GIF\nVOID\n</keep>\n\n<text>\n本文です。\n</text>"))
                .isEqualTo("本文です。");
        assertThat(AiTranslationService.stripInputWrapper("<keep>GIF, VOID</keep>\n\n<text>\n本文です。\n</text>"))
                .isEqualTo("本文です。");
    }

    @Test
    void 닫히지_않은_keep_블록은_본문의_keep까지_삼키지_않는다() {
        assertThat(AiTranslationService.stripInputWrapper("<keep>\nGIF\n\nGIFは<keep>VOID</keep>のサービスです。"))
                .endsWith("GIFはVOIDのサービスです。");
    }

    @Test
    void 입력_틀이_없는_번역은_그대로_둔다() {
        String translated = "GIFは運営プラットフォームです。\n\n## 機能\n- `<div>` を使う";

        assertThat(AiTranslationService.stripInputWrapper(translated)).isEqualTo(translated);
    }

    @Test
    void 본문_중간의_한_줄짜리_keep은_태그만_지우고_글자는_남긴다() {
        assertThat(AiTranslationService.stripInputWrapper("<keep>GIF</keep>は<keep>VOID</keep>チームのサービスです。"))
                .isEqualTo("GIFはVOIDチームのサービスです。");
        assertThat(AiTranslationService.stripInputWrapper("<text>\n<keep>GIF</keep>は運営です。\n</text>"))
                .isEqualTo("GIFは運営です。");
    }

    @Test
    void 틀만_있고_번역문이_없으면_실패로_본다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(false)))
                .willReturn(new ChatResult("<keep>\nGIF\n</keep>\n\n<text>\n</text>", false));

        assertThatThrownBy(() -> service.translateToJapanese("GIF", List.of("GIF")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("번역 결과가 비어 있습니다.");
    }

    @Test
    void 잘린_번역은_실패로_본다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), anyBoolean()))
                .willReturn(new ChatResult("途中まで", true));

        assertThatThrownBy(() -> service.translateToJapanese("소개", List.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 키가_없으면_OpenAI를_호출하지_않는다() {
        given(openAiService.isConfigured()).willReturn(false);

        assertThatThrownBy(() -> service.translateToJapanese("소개", List.of()))
                .isInstanceOf(IllegalStateException.class);
        verify(openAiService, never()).generate(anyString(), anyString(), anyInt(), anyBoolean());
    }

    private void respondNames(String json) {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult(json, false));
    }

    @Test
    void 이름들을_JSON으로_한_번에_요청하고_검증한_표기를_돌려준다() throws Exception {
        respondNames("""
                {"translations":[{"id":"0","ja":" テキサス "},{"id":"1","ja":"イ・ハギョン"},{"id":"2","ja":"GIF ヘッサル"}]}""");

        Map<String, String> result = service.transliterateNamesToJapanese(List.of(
                new NameToTransliterate("0", NameTranslationKind.TITLE, "텍사스"),
                new NameToTransliterate("1", NameTranslationKind.PERSON, "이하경"),
                new NameToTransliterate("2", NameTranslationKind.TITLE, "GIF 햇살")));

        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of(
                "0", "テキサス", "1", "イ・ハギョン", "2", "GIF ヘッサル"));

        ArgumentCaptor<String> systemPrompt = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAiService).generate(systemPrompt.capture(), userPrompt.capture(), anyInt(), eq(true));
        assertThat(systemPrompt.getValue()).contains("JSON", "가타카나", "PERSON", "・");
        assertThat(new ObjectMapper().readTree(userPrompt.getValue()).get("names").toString())
                .isEqualTo("[{\"id\":\"0\",\"kind\":\"TITLE\",\"text\":\"텍사스\"},"
                        + "{\"id\":\"1\",\"kind\":\"PERSON\",\"text\":\"이하경\"},"
                        + "{\"id\":\"2\",\"kind\":\"TITLE\",\"text\":\"GIF 햇살\"}]");
    }

    @Test
    void 이름에_따옴표가_있어도_요청_JSON이_깨지지_않는다() throws Exception {
        respondNames("{\"translations\":[]}");

        service.transliterateNamesToJapanese(List.of(new NameToTransliterate("0", NameTranslationKind.TITLE, "\"햇살\" 팀")));

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAiService).generate(anyString(), userPrompt.capture(), anyInt(), eq(true));
        assertThat(new ObjectMapper().readTree(userPrompt.getValue()).get("names").get(0).get("text").asText())
                .isEqualTo("\"햇살\" 팀");
    }

    @Test
    void 검증에_실패한_항목은_돌려주지_않는다() {
        respondNames("""
                {"translations":[
                  {"id":"1","ja":"  "},
                  {"id":"2","ja":"%s"},
                  {"id":"3","ja":"텍사스"},
                  {"id":"4","ja":"gif ヘッサル"},
                  {"id":"5","ja":"ポビ"},{"id":"5","ja":"ポービ"},
                  {"id":"6","ja":123},
                  {"id":"7","ja":"VOID2 ボイド"},
                  {"id":"99","ja":"ナゾ"}
                ]}""".formatted("ア".repeat(256)));

        Map<String, String> result = service.transliterateNamesToJapanese(List.of(
                new NameToTransliterate("0", NameTranslationKind.TITLE, "누락"),
                new NameToTransliterate("1", NameTranslationKind.TITLE, "빈값"),
                new NameToTransliterate("2", NameTranslationKind.TITLE, "긴값"),
                new NameToTransliterate("3", NameTranslationKind.TITLE, "텍사스"),
                new NameToTransliterate("4", NameTranslationKind.TITLE, "GIF 햇살"),
                new NameToTransliterate("5", NameTranslationKind.TITLE, "포비"),
                new NameToTransliterate("6", NameTranslationKind.TITLE, "숫자"),
                new NameToTransliterate("7", NameTranslationKind.TITLE, "VOID2 보이드")));

        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of("7", "VOID2 ボイド"));
    }

    @Test
    void 뜻을_번역하거나_가타카나가_아닌_글자가_섞이면_받지_않는다() {
        assertThat(AiTranslationService.isValidTransliteration("햇살", "日差し")).isFalse();
        assertThat(AiTranslationService.isValidTransliteration("햇살", "Sunshine")).isFalse();
        assertThat(AiTranslationService.isValidTransliteration("GIF 햇살", "GIF Sun")).isFalse();
        assertThat(AiTranslationService.isValidTransliteration("햇살", "へっさる")).isFalse();

        assertThat(AiTranslationService.isValidTransliteration("햇살", "ヘッサル")).isTrue();
        assertThat(AiTranslationService.isValidTransliteration("이하경", "イ・ハギョン")).isTrue();
        assertThat(AiTranslationService.isValidTransliteration("GIF 햇살", "GIF ヘッサル")).isTrue();
        assertThat(AiTranslationService.isValidTransliteration("텍사스!", "テキサス!")).isTrue();
    }

    @Test
    void 이름_표기_응답이_JSON이_아니거나_translations가_없으면_실패로_본다() {
        respondNames("テキサス");
        List<NameToTransliterate> names = List.of(new NameToTransliterate("0", NameTranslationKind.TITLE, "텍사스"));

        assertThatThrownBy(() -> service.transliterateNamesToJapanese(names)).isInstanceOf(IllegalStateException.class);

        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult("{\"result\":[]}", false));
        assertThatThrownBy(() -> service.transliterateNamesToJapanese(names)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 잘린_이름_표기는_실패로_본다() {
        given(openAiService.isConfigured()).willReturn(true);
        given(openAiService.generate(anyString(), anyString(), anyInt(), eq(true)))
                .willReturn(new ChatResult("{\"translations\":[", true));

        assertThatThrownBy(() -> service.transliterateNamesToJapanese(
                List.of(new NameToTransliterate("0", NameTranslationKind.TITLE, "텍사스"))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 키가_없으면_이름_표기도_OpenAI를_호출하지_않는다() {
        given(openAiService.isConfigured()).willReturn(false);

        assertThatThrownBy(() -> service.transliterateNamesToJapanese(
                List.of(new NameToTransliterate("0", NameTranslationKind.TITLE, "텍사스"))))
                .isInstanceOf(IllegalStateException.class);
        verify(openAiService, never()).generate(anyString(), anyString(), anyInt(), anyBoolean());
    }
}
