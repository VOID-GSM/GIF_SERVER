package com.example.gifserverv2.domain.retrospective.repository;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;

/** 댓글 좋아요와 그 댓글, 댓글이 달린 기록을 한 쿼리로 읽은 결과 */
public record RetrospectiveCommentLikeWithComment(RetrospectiveCommentLikeJpaEntity like,
                                                  RetrospectiveCommentJpaEntity comment,
                                                  Retrospective retrospective) {
}
