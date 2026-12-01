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
