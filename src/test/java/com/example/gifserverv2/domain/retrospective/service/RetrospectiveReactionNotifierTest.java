package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RetrospectiveReactionNotifierTest {

    @Mock ApplicationEventPublisher eventPublisher;
    @Mock RetrospectiveRepository retrospectiveRepository;
    @Mock UserRepository userRepository;

    MutableClock clock;
    RetrospectiveReactionNotifier notifier;
    Retrospective retrospective;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-31T00:00:00Z"));
        notifier = new RetrospectiveReactionNotifier(eventPublisher, retrospectiveRepository, userRepository, clock, 3);
        retrospective = Retrospective.builder().id(15L).userId(1L).title("회고").build();
        lenient().when(userRepository.findById(anyLong())).thenReturn(Optional.empty());
    }

    @Test
    void 같은_사람의_같은_기록_좋아요는_한_시간에_한_번만_알린다() {
        notifier.notifyLiked(retrospective, 2L);
        notifier.notifyLiked(retrospective, 2L);
        verify(eventPublisher, times(1)).publishEvent(any(PushAfterCommitEvent.class));

        notifier.notifyLiked(retrospective, 3L);
        verify(eventPublisher, times(2)).publishEvent(any(PushAfterCommitEvent.class));

        clock.advanceBy(RetrospectiveReactionNotifier.LIKE_NOTIFY_INTERVAL);
        notifier.notifyLiked(retrospective, 2L);
        verify(eventPublisher, times(3)).publishEvent(any(PushAfterCommitEvent.class));
    }

    @Test
    void 좋아요_트랜잭션이_롤백되면_기록하지_않아_다시_누를_때_알린다() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            notifier.notifyLiked(retrospective, 2L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        notifier.notifyLiked(retrospective, 2L);
        verify(eventPublisher, times(2)).publishEvent(any(PushAfterCommitEvent.class));
    }

    @Test
    void 만료되지_않은_기록이_상한을_넘으면_비워서_메모리를_지킨다() {
        for (long likerId = 2; likerId <= 4; likerId++) {
            notifier.notifyLiked(retrospective, likerId);
        }
        assertThat(notifier.trackedLikeCount()).isEqualTo(3);

        notifier.notifyLiked(retrospective, 5L);

        assertThat(notifier.trackedLikeCount()).isEqualTo(1);
        verify(eventPublisher, times(4)).publishEvent(any(PushAfterCommitEvent.class));
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceBy(java.time.Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
