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

    private static final Set<Permission> REQUIRED_PERMISSIONS = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND);

    @Autowired(required = false)
    private JDA jda;

    @Value("${app.discord.notice-channel-id:}")
    private String noticeChannelIds;

    @Value("${app.discord.title-prefix:}")
    private String titlePrefix;

    public void sendNotice(String title, String content, String linkUrl, List<String> mentionRoleIds) {
        if (jda == null) {
            log.warn("디스코드 봇이 초기화되지 않아 메시지를 보내지 않습니다.");
            return;
        }
        if (noticeChannelIds == null || noticeChannelIds.isBlank()) {
            log.warn("공지 채널 ID가 설정되지 않아 메시지를 보내지 않습니다.");
            return;
        }
        if (jda.getStatus() != JDA.Status.CONNECTED) {
            log.warn("디스코드 봇이 연결되지 않은 상태에서 전송을 시도합니다. status={}", jda.getStatus());
        }

        List<String> channelIds = Arrays.stream(noticeChannelIds.split(","))
                .map(String::trim)
                .filter(id -> !id.isBlank())
                .toList();

        for (String channelId : channelIds) {
            try {
                StandardGuildMessageChannel channel = jda.getChannelById(StandardGuildMessageChannel.class, channelId);
                if (channel == null) {
                    log.error("채널을 찾을 수 없습니다. 텍스트·공지 채널이 아니거나 봇이 채널이 있는 서버에 들어가 있지 않은지 확인하세요. channelId={}", channelId);
                    continue;
                }
                Set<Permission> granted = channel.getGuild().getSelfMember().getPermissions(channel);
                List<Permission> missing = REQUIRED_PERMISSIONS.stream()
                        .filter(permission -> !granted.contains(permission))
                        .toList();
                if (!missing.isEmpty()) {
                    log.error("봇에게 채널 권한이 없어 메시지를 보내지 않습니다. channelId={}, missing={}", channelId, missing);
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
                        log.warn("멘션 허용이 아닌 역할이라 알림이 울리지 않습니다. 역할의 멘션 허용이나 봇의 MESSAGE_MENTION_EVERYONE 권한을 확인하세요. channelId={}, roleIds={}", channelId, unmentionableRoleIds);
                    }
                }
                channel.sendMessage(buildMessage(title, content, linkUrl, guildRoleIds))
                        .setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
                        .mentionRoles(guildRoleIds)
                        .queue(
                                message -> log.info("디스코드 메시지 전송 완료. channelId={}, messageId={}", channelId, message.getId()),
                                error -> log.error("디스코드 메시지 전송 실패. channelId={}", channelId, error)
                        );
            } catch (Exception e) {
                log.error("디스코드 메시지 전송 실패. channelId={}", channelId, e);
            }
        }
    }

    private String buildMessage(String title, String content, String linkUrl, List<String> roleIds) {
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

        String link = linkUrl == null ? "" : "\n\n[공지 보러 가기](<" + linkUrl + ">)";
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
