package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;

/** 댓글과 댓글이 달린 기록을 한 쿼리로 읽은 결과 */
public record RetrospectiveCommentWithPost(RetrospectiveCommentJpaEntity comment, Retrospective retrospective) {
}
