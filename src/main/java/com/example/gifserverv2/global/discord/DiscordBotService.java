package com.example.gifserverv2.global.discord;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DiscordBotService {

    @Autowired(required = false)
    private JDA jda;

    @Value("${app.discord.notice-channel-id:}")
    private String noticeChannelIds;

    @Value("${app.discord.title-prefix:}")
    private String titlePrefix;

    public void sendNoticeEmbed(MessageEmbed embed, List<String> mentionRoleIds) {
        if (jda == null) {
            log.warn("디스코드 봇이 초기화되지 않아 메시지를 보내지 않습니다.");
            return;
        }
        if (noticeChannelIds == null || noticeChannelIds.isBlank()) {
            log.warn("공지 채널 ID가 설정되지 않아 메시지를 보내지 않습니다.");
            return;
        }

        List<String> channelIds = Arrays.stream(noticeChannelIds.split(","))
                .map(String::trim)
                .filter(id -> !id.isBlank())
                .toList();
        MessageEmbed titledEmbed = withTitlePrefix(embed);

        for (String channelId : channelIds) {
            try {
                TextChannel channel = jda.getTextChannelById(channelId);
                if (channel == null) {
                    log.error("채널을 찾을 수 없습니다. channelId={}", channelId);
                    continue;
                }
                String mentions = mentionRoleIds.stream()
                        .filter(roleId -> channel.getGuild().getRoleById(roleId) != null)
                        .map(roleId -> "<@&" + roleId + ">")
                        .collect(Collectors.joining(" "));
                if (mentions.isEmpty()) {
                    channel.sendMessageEmbeds(titledEmbed).queue();
                } else {
                    channel.sendMessage(mentions)
                            .setEmbeds(titledEmbed)
                            .setAllowedMentions(EnumSet.of(Message.MentionType.ROLE))
                            .queue();
                }
            } catch (Exception e) {
                log.error("디스코드 메시지 전송 실패. channelId={}", channelId, e);
            }
        }
    }

    private MessageEmbed withTitlePrefix(MessageEmbed embed) {
        if (titlePrefix == null || titlePrefix.isBlank() || embed.getTitle() == null) {
            return embed;
        }
        String title = titlePrefix.trim() + " " + embed.getTitle();
        if (title.length() > MessageEmbed.TITLE_MAX_LENGTH) {
            title = title.substring(0, MessageEmbed.TITLE_MAX_LENGTH - 1) + "…";
        }
        return new EmbedBuilder(embed)
                .setTitle(title, embed.getUrl())
                .build();
    }
}