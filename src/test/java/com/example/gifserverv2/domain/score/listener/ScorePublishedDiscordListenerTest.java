package com.example.gifserverv2.domain.score.listener;

import com.example.gifserverv2.domain.push.event.ScorePublishedEvent;
import com.example.gifserverv2.global.discord.DiscordBotService;
import com.example.gifserverv2.global.discord.DiscordMentionRoles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ScorePublishedDiscordListenerTest {

    private final ScorePublishedEvent event =
            new ScorePublishedEvent(List.of(1L), "📊 [점수 공지]", "본문", "/rank", "score-1");

    private DiscordBotService discordBotService;
    private ScorePublishedDiscordListener listener;

    @BeforeEach
    void setUp() {
        discordBotService = mock(DiscordBotService.class);
        listener = new ScorePublishedDiscordListener(discordBotService, new DiscordMentionRoles("111", "222", "333"));
        ReflectionTestUtils.setField(listener, "clientBaseUrl", "https://gif.io.kr/");
    }

    @Test
    void 순위는_빼고_공지_사실과_순위_페이지_링크만_보낸다() {
        listener.handle(event);

        verify(discordBotService).sendNotice(
                eq("순위 공지"),
                eq("GIF 순위가 공지되었습니다. GIF에서 순위를 확인해 주세요!"),
                eq("https://gif.io.kr/rank"),
                eq("순위 확인하러 가기"),
                eq(List.of("111", "222", "333")));
    }

    @Test
    void 학생_웹_주소가_없으면_링크_없이_보낸다() {
        ReflectionTestUtils.setField(listener, "clientBaseUrl", "");

        listener.handle(event);

        verify(discordBotService).sendNotice(any(), any(), isNull(), any(), anyList());
    }

    @Test
    void 디스코드_전송이_실패해도_예외를_밖으로_던지지_않는다() {
        doThrow(new RuntimeException("discord down"))
                .when(discordBotService).sendNotice(any(), any(), any(), any(), anyList());

        assertThatCode(() -> listener.handle(event)).doesNotThrowAnyException();
    }
}
