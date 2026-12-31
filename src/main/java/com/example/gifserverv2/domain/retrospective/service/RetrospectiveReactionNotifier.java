package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 활동 기록 좋아요·댓글·댓글 좋아요를 받은 사람에게 알림 내역과 Web Push 를 보낸다 (#519).
 * 이벤트는 커밋 후에 보내지므로 반응이 롤백되면 알림도 가지 않는다.
 * 좋아요를 눌렀다 취소하고 다시 누르는 연타로 알림이 여러 번 가지 않게, 같은 사람의 같은 대상 좋아요는 일정 시간 한 번만 보낸다.
 * 기록은 서버 메모리에 두므로 재시작하면 비워지고 인스턴스마다 따로 센다.
 */
@Component
public class RetrospectiveReactionNotifier {

    static final Duration LIKE_NOTIFY_INTERVAL = Duration.ofHours(1);
    private static final int MAX_TRACKED_LIKES = 10_000;
    private static final int TITLE_PREVIEW_LENGTH = 30;
    private static final int COMMENT_PREVIEW_LENGTH = 40;
    private static final String UNKNOWN_NAME = "누군가";

    private final ApplicationEventPublisher eventPublisher;
    private final RetrospectiveRepository retrospectiveRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final int maxTrackedLikes;
    private final Map<String, Instant> lastLikeNotifiedAt = new ConcurrentHashMap<>();

    @Autowired
    public RetrospectiveReactionNotifier(ApplicationEventPublisher eventPublisher,
                                         RetrospectiveRepository retrospectiveRepository,
                                         UserRepository userRepository) {
        this(eventPublisher, retrospectiveRepository, userRepository, Clock.systemUTC(), MAX_TRACKED_LIKES);
    }

    RetrospectiveReactionNotifier(ApplicationEventPublisher eventPublisher,
                                  RetrospectiveRepository retrospectiveRepository,
                                  UserRepository userRepository, Clock clock, int maxTrackedLikes) {
        this.eventPublisher = eventPublisher;
        this.retrospectiveRepository = retrospectiveRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.maxTrackedLikes = maxTrackedLikes;
    }

    int trackedLikeCount() {
        return lastLikeNotifiedAt.size();
    }

    void notifyLiked(Retrospective retrospective, Long likerId) {
        if (retrospective.isOwnedBy(likerId) || !shouldNotifyLike("post", retrospective.getId(), likerId)) {
            return;
        }
        PushMessageTemplate template = PushMessageTemplate.RETROSPECTIVE_LIKED;
        publish(retrospective.getUserId(), template,
                template.formatBody(nameOf(likerId), preview(retrospective.getTitle(), TITLE_PREVIEW_LENGTH)),
                retrospective.getId(), likerId);
    }

    void notifyCommented(Long retrospectiveId, RetrospectiveCommentJpaEntity comment) {
        Retrospective retrospective = retrospectiveRepository.findById(retrospectiveId).orElse(null);
        if (retrospective == null || retrospective.isOwnedBy(comment.getUserId())) {
            return;
        }
        PushMessageTemplate template = PushMessageTemplate.RETROSPECTIVE_COMMENTED;
        publish(retrospective.getUserId(), template,
                template.formatBody(comment.getAuthorName(), preview(retrospective.getTitle(), TITLE_PREVIEW_LENGTH),
                        preview(comment.getContent(), COMMENT_PREVIEW_LENGTH)),
                retrospectiveId, comment.getId());
    }

    void notifyCommentLiked(RetrospectiveCommentJpaEntity comment, Long likerId) {
        if (comment.isOwnedBy(likerId) || !shouldNotifyLike("comment", comment.getId(), likerId)) {
            return;
        }
        PushMessageTemplate template = PushMessageTemplate.RETROSPECTIVE_COMMENT_LIKED;
        publish(comment.getUserId(), template,
                template.formatBody(nameOf(likerId), preview(comment.getContent(), COMMENT_PREVIEW_LENGTH)),
                comment.getRetrospectiveId(), comment.getId(), likerId);
    }

    private void publish(Long receiverId, PushMessageTemplate template, String body, Long retrospectiveId, Object... tagIds) {
        Object[] ids = new Object[tagIds.length + 1];
        ids[0] = retrospectiveId;
        System.arraycopy(tagIds, 0, ids, 1, tagIds.length);
        eventPublisher.publishEvent(new PushAfterCommitEvent(List.of(receiverId), template, body,
                template.formatTargetUrl(retrospectiveId), template.formatTag(ids)));
    }

    private boolean shouldNotifyLike(String target, Long targetId, Long likerId) {
        Instant now = clock.instant();
        if (lastLikeNotifiedAt.size() >= maxTrackedLikes) {
            lastLikeNotifiedAt.values().removeIf(sentAt -> !sentAt.plus(LIKE_NOTIFY_INTERVAL).isAfter(now));
            // 만료된 것을 지워도 상한이면 비운다. 비워도 알림이 한 번 더 갈 수 있을 뿐이다
            if (lastLikeNotifiedAt.size() >= maxTrackedLikes) {
                lastLikeNotifiedAt.clear();
            }
        }
        String key = target + ':' + targetId + ':' + likerId;
        Instant previous = lastLikeNotifiedAt.get(key);
        if (previous != null && previous.plus(LIKE_NOTIFY_INTERVAL).isAfter(now)) {
            return false;
        }
        // 롤백된 좋아요는 알림이 가지 않으므로, 커밋된 뒤에만 보낸 것으로 기록한다
        afterCommit(() -> lastLikeNotifiedAt.put(key, now));
        return true;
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

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(UserEntity::getName).orElse(UNKNOWN_NAME);
    }

    private static String preview(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String oneLine = text.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= maxLength ? oneLine : oneLine.substring(0, maxLength) + "…";
    }
}
