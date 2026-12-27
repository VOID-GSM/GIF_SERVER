package com.example.gifserverv2.domain.score.listener;

import com.example.gifserverv2.domain.push.event.ScorePublishedEvent;
import com.example.gifserverv2.global.discord.DiscordBotService;
import com.example.gifserverv2.global.discord.DiscordMentionRoles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScorePublishedDiscordListener {

    static final String TITLE = "순위 공지";
    static final String CONTENT = "GIF 순위가 공지되었습니다. GIF에서 순위를 확인해 주세요!";
    static final String LINK_LABEL = "순위 확인하러 가기";

    private final DiscordBotService discordBotService;
    private final DiscordMentionRoles discordMentionRoles;

    @Value("${app.client-base-url:}")
    private String clientBaseUrl;

    // 커밋 뒤 콜백의 예외는 이미 공지된 요청을 500으로 만들므로 여기서 삼킨다.
    @TransactionalEventListener
    public void handle(ScorePublishedEvent event) {
        try {
            discordBotService.sendNotice(TITLE, CONTENT, rankUrl(event.targetUrl()), LINK_LABEL, mentionRoleIds());
        } catch (RuntimeException e) {
            log.error("Failed to send score notice to Discord", e);
        }
    }

    private List<String> mentionRoleIds() {
        List<String> roleIds = new ArrayList<>(discordMentionRoles.gradeRoleIds(1));
        roleIds.addAll(discordMentionRoles.gradeRoleIds(2));
        roleIds.addAll(discordMentionRoles.teacherRoleIds());
        return roleIds;
    }

    private String rankUrl(String targetUrl) {
        if (clientBaseUrl == null || clientBaseUrl.isBlank() || targetUrl == null) return null;
        return clientBaseUrl.trim().replaceAll("/+$", "") + targetUrl;
    }
}
