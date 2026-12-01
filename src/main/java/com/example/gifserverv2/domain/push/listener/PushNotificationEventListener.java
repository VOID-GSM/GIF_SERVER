package com.example.gifserverv2.domain.push.listener;

import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.push.event.ScorePublishedEvent;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class PushNotificationEventListener {

    private final PushSenderService pushSenderService;

    @TransactionalEventListener
    public void handlePushAfterCommitEvent(PushAfterCommitEvent event) {
        pushSenderService.sendBulkNotificationsAsync(
                event.userIds(),
                event.template().getTitle(),
                event.body(),
                event.targetUrl(),
                event.tag()
        );
    }

    @Async
    @EventListener
    public void handleScorePublishedEvent(ScorePublishedEvent event) {
        pushSenderService.sendBulkNotifications(
                event.userIds(),
                event.title(),
                event.body(),
                event.targetUrl(),
                event.tag()
        );
    }
}
