package com.example.gifserverv2.domain.push.event;

import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;

import java.util.List;

public record PushAfterCommitEvent(
        List<Long> userIds,
        PushMessageTemplate template,
        String body,
        String targetUrl,
        String tag
) {
}
