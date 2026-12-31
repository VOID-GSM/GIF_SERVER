package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.entity.Notice;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.global.discord.DiscordBotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
class NoticeNotifier {

    private static final String UNKNOWN_AUTHOR_NAME = "한";

    private final ApplicationEventPublisher eventPublisher;
    private final DiscordBotService discordBotService;

    @Value("${app.client-base-url:}")
    private String clientBaseUrl;

    void notifyTaggedTeachers(Notice notice, List<Long> teacherIds, Long authorId, String authorName,
                              boolean byStudentCouncil) {
        List<Long> userIds = teacherIds.stream()
                .filter(id -> !Objects.equals(id, authorId))
                .toList();
        if (userIds.isEmpty()) return;

        PushMessageTemplate template = byStudentCouncil
                ? PushMessageTemplate.NOTICE_TEACHER_TAGGED_BY_STUDENT_COUNCIL
                : PushMessageTemplate.NOTICE_TEACHER_TAGGED;
        eventPublisher.publishEvent(new PushAfterCommitEvent(userIds, template,
                template.formatBody(authorName != null ? authorName : UNKNOWN_AUTHOR_NAME, notice.getTitle()),
                template.formatTargetUrl(notice.getId()),
                template.formatTag(notice.getId())));
    }

    // afterCommit 콜백의 예외는 이미 커밋된 요청을 500으로 만들므로 여기서 삼킨다.
    void sendDiscordAfterCommit(Notice notice, List<String> mentionRoleIds) {
        String title = notice.getTitle();
        String content = notice.getContent();
        String linkUrl = noticeUrl(notice.getId());
        List<String> imageUrls = List.copyOf(notice.getImageUrls());
        afterCommit(() -> {
            try {
                discordBotService.sendNotice(title, content, linkUrl, DiscordBotService.DEFAULT_LINK_LABEL,
                        mentionRoleIds, imageUrls);
            } catch (RuntimeException e) {
                log.error("Failed to send notice to Discord after commit", e);
            }
        });
    }

    private String noticeUrl(Long noticeId) {
        if (clientBaseUrl == null || clientBaseUrl.isBlank()) return null;
        return clientBaseUrl.trim().replaceAll("/+$", "") + "/notice/" + noticeId;
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
