package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.entity.Notice;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
class NoticeNotifier {

    private static final String UNKNOWN_AUTHOR_NAME = "한";

    private final ApplicationEventPublisher eventPublisher;

    void notifyTaggedTeachers(Notice notice, Long authorId, String authorName) {
        List<Long> userIds = notice.getTaggedTeacherIds().stream()
                .filter(id -> !Objects.equals(id, authorId))
                .toList();
        if (userIds.isEmpty()) return;

        PushMessageTemplate template = PushMessageTemplate.NOTICE_TEACHER_TAGGED;
        eventPublisher.publishEvent(new PushAfterCommitEvent(userIds, template,
                template.formatBody(authorName != null ? authorName : UNKNOWN_AUTHOR_NAME, notice.getTitle()),
                template.formatTargetUrl(notice.getId()),
                template.formatTag(notice.getId())));
    }
}
