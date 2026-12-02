package com.example.gifserverv2.global.discord;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiscordBotServiceTest {

    private DiscordBotService discordBotService;
    private TextChannel channel;

    @BeforeEach
    void setUp() {
        JDA jda = mock(JDA.class);
        channel = mock(TextChannel.class);
        when(jda.getTextChannelById("1")).thenReturn(channel);
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(mock(MessageCreateAction.class));

        discordBotService = new DiscordBotService();
        ReflectionTestUtils.setField(discordBotService, "jda", jda);
        ReflectionTestUtils.setField(discordBotService, "noticeChannelIds", "1");
    }

    @Test
    void 제목_접두어가_있으면_임베드_제목_앞에_붙인다() {
        ReflectionTestUtils.setField(discordBotService, "titlePrefix", "[개발]");

        discordBotService.sendNoticeEmbed(embed("📢 공지"), List.of());

        assertThat(sentEmbed().getTitle()).isEqualTo("[개발] 📢 공지");
        assertThat(sentEmbed().getDescription()).isEqualTo("내용");
    }

    @Test
    void 제목_접두어가_비어_있으면_제목을_그대로_보낸다() {
        ReflectionTestUtils.setField(discordBotService, "titlePrefix", "");

        discordBotService.sendNoticeEmbed(embed("📢 공지"), List.of());

        assertThat(sentEmbed().getTitle()).isEqualTo("📢 공지");
    }

    @Test
    void 접두어를_붙여_제목_길이_제한을_넘으면_자른다() {
        ReflectionTestUtils.setField(discordBotService, "titlePrefix", "[개발]");

        discordBotService.sendNoticeEmbed(embed("가".repeat(MessageEmbed.TITLE_MAX_LENGTH)), List.of());

        assertThat(sentEmbed().getTitle())
                .hasSize(MessageEmbed.TITLE_MAX_LENGTH)
                .startsWith("[개발] ")
                .endsWith("…");
    }

    private MessageEmbed embed(String title) {
        return new EmbedBuilder().setTitle(title).setDescription("내용").build();
    }

    private MessageEmbed sentEmbed() {
        ArgumentCaptor<MessageEmbed> captor = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(channel).sendMessageEmbeds(captor.capture());
        return captor.getValue();
    }
}
