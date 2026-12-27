package com.example.gifserverv2.global.discord;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DiscordBotService {

    private static final String DEFAULT_LINK_LABEL = "공지 보러 가기";

    private static final Set<Permission> REQUIRED_PERMISSIONS = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND);

    @Autowired(required = false)
    private JDA jda;

    @Value("${app.discord.notice-channel-id:}")
    private String noticeChannelIds;

    @Value("${app.discord.title-prefix:}")
    private String titlePrefix;

    public void sendNotice(String title, String content, String linkUrl, List<String> mentionRoleIds) {
        sendNotice(title, content, linkUrl, DEFAULT_LINK_LABEL, mentionRoleIds);
    }

    public void sendNotice(String title, String content, String linkUrl, String linkLabel, List<String> mentionRoleIds) {
        if (jda == null) {
            log.warn("Discord bot is not initialized; not sending message.");
            return;
        }
        if (noticeChannelIds == null || noticeChannelIds.isBlank()) {
            log.warn("Notice channel ID is not set; not sending message.");
            return;
        }
        if (jda.getStatus() != JDA.Status.CONNECTED) {
            log.warn("Sending while Discord bot is not connected. status={}", jda.getStatus());
        }

        List<String> channelIds = Arrays.stream(noticeChannelIds.split(","))
                .map(String::trim)
                .filter(id -> !id.isBlank())
                .toList();

        for (String channelId : channelIds) {
            try {
                StandardGuildMessageChannel channel = jda.getChannelById(StandardGuildMessageChannel.class, channelId);
                if (channel == null) {
                    log.error("Channel not found. Check that it is a text or news channel and that the bot has joined its server. channelId={}", channelId);
                    continue;
                }
                Set<Permission> granted = channel.getGuild().getSelfMember().getPermissions(channel);
                List<Permission> missing = REQUIRED_PERMISSIONS.stream()
                        .filter(permission -> !granted.contains(permission))
                        .toList();
                if (!missing.isEmpty()) {
                    log.error("Bot lacks channel permissions; not sending message. channelId={}, missing={}", channelId, missing);
                    continue;
                }
                List<String> guildRoleIds = mentionRoleIds.stream()
                        .filter(roleId -> channel.getGuild().getRoleById(roleId) != null)
                        .toList();
                if (!granted.contains(Permission.MESSAGE_MENTION_EVERYONE)) {
                    List<String> unmentionableRoleIds = guildRoleIds.stream()
                            .filter(roleId -> {
                                Role role = channel.getGuild().getRoleById(roleId);
                                return role != null && !role.isMentionable();
                            })
                            .toList();
                    if (!unmentionableRoleIds.isEmpty()) {
                        log.warn("Roles are not mentionable, so members will not be notified. Check the roles' mentionable setting or the bot's MESSAGE_MENTION_EVERYONE permission. channelId={}, roleIds={}", channelId, unmentionableRoleIds);
                    }
                }
                channel.sendMessage(buildMessage(title, content, linkUrl, linkLabel, guildRoleIds))
                        .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                        .mentionRoles(guildRoleIds)
                        .queue(
                                message -> log.info("Discord message sent. channelId={}, messageId={}", channelId, message.getId()),
                                error -> log.error("Failed to send Discord message. channelId={}", channelId, error)
                        );
            } catch (Exception e) {
                log.error("Failed to send Discord message. channelId={}", channelId, e);
            }
        }
    }

    private String buildMessage(String title, String content, String linkUrl, String linkLabel, List<String> roleIds) {
        StringBuilder message = new StringBuilder();
        if (!roleIds.isEmpty()) {
            message.append(roleIds.stream()
                    .map(roleId -> "<@&" + roleId + ">")
                    .collect(Collectors.joining(" ")))
                    .append('\n');
        }
        message.append("# ");
        if (titlePrefix != null && !titlePrefix.isBlank()) {
            message.append(titlePrefix.trim()).append(' ');
        }
        message.append(title.replace('\n', ' ')).append('\n').append(content);

        String link = linkUrl == null ? "" : "\n\n[" + linkLabel + "](<" + linkUrl + ">)";
        int limit = Message.MAX_CONTENT_LENGTH - link.length();
        if (message.length() <= limit) {
            return message + link;
        }
        int end = limit - 1;
        if (Character.isHighSurrogate(message.charAt(end - 1))) {
            end--;
        }
        return message.substring(0, end) + "…" + link;
    }
}
