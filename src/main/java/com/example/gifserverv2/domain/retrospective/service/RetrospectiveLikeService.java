package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.engagement.dto.response.LikeResponse;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RetrospectiveLikeService {

    private final RetrospectiveAccessGuard accessGuard;
    private final RetrospectiveLikeJpaRepository likeRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;

    @Transactional
    public LikeResponse toggleLike(Long userId, Long retrospectiveId) {
        accessGuard.lockReadable(userId, retrospectiveId);
        boolean liked = likeRepository.deleteByRetrospectiveIdAndUserId(retrospectiveId, userId) == 0;
        if (liked) {
            likeRepository.save(new RetrospectiveLikeJpaEntity(retrospectiveId, userId));
        }
        return new LikeResponse(liked, likeRepository.countByRetrospectiveId(retrospectiveId));
    }

    @Transactional
    public LikeResponse toggleCommentLike(Long userId, Long retrospectiveId, Long commentId) {
        accessGuard.lockReadable(userId, retrospectiveId);
        commentRepository.findById(commentId)
                .filter(c -> c.getRetrospectiveId().equals(retrospectiveId) && c.isVisible())
                .orElseThrow(RetrospectiveException::commentNotFound);

        boolean liked = commentLikeRepository.deleteByCommentIdAndUserId(commentId, userId) == 0;
        if (liked) {
            commentLikeRepository.save(new RetrospectiveCommentLikeJpaEntity(commentId, userId));
        }
        return new LikeResponse(liked, commentLikeRepository.countByCommentId(commentId));
    }
}
