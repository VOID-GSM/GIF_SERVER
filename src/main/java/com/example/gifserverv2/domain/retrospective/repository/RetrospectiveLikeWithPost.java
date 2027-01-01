package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;

/** 기록 좋아요와 그 기록을 한 쿼리로 읽은 결과 */
public record RetrospectiveLikeWithPost(RetrospectiveLikeJpaEntity like, Retrospective retrospective) {
}
