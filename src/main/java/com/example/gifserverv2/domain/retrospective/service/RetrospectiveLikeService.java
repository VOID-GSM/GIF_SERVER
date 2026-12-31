package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.engagement.dto.response.LikeResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RetrospectiveLikeService {

    private final RetrospectiveAccessGuard accessGuard;
    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveLikeJpaRepository likeRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    private final RetrospectiveReactionNotifier reactionNotifier;

    @Transactional
    public LikeResponse toggleLike(Long userId, Long retrospectiveId) {
        accessGuard.lockReadable(userId, retrospectiveId);
        // 없는 행을 DELETE하면 갭 락이 남아 다른 기록의 좋아요와 데드락이 날 수 있어, 먼저 조회한다
        Retrospective retrospective = retrospectiveRepository.findById(retrospectiveId)
                .orElseThrow(RetrospectiveException::notFound);
        boolean liked = !likeRepository.existsByRetrospectiveIdAndUserId(retrospectiveId, userId);
        if (liked) {
            likeRepository.save(new RetrospectiveLikeJpaEntity(retrospectiveId, userId));
            retrospective.increaseLikeCount();
            reactionNotifier.notifyLiked(retrospective, userId);
        } else {
            likeRepository.deleteByRetrospectiveIdAndUserId(retrospectiveId, userId);
            retrospective.decreaseLikeCount();
        }
        return new LikeResponse(liked, likeRepository.countByRetrospectiveId(retrospectiveId));
    }

    @Transactional
    public LikeResponse toggleCommentLike(Long userId, Long retrospectiveId, Long commentId) {
        accessGuard.lockReadable(userId, retrospectiveId);
        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId)
                .filter(c -> c.getRetrospectiveId().equals(retrospectiveId) && c.isVisible())
                .orElseThrow(RetrospectiveException::commentNotFound);

        boolean liked = !commentLikeRepository.existsByCommentIdAndUserId(commentId, userId);
        if (liked) {
            commentLikeRepository.save(new RetrospectiveCommentLikeJpaEntity(commentId, userId));
            reactionNotifier.notifyCommentLiked(comment, userId);
        } else {
            commentLikeRepository.deleteByCommentIdAndUserId(commentId, userId);
        }
        return new LikeResponse(liked, commentLikeRepository.countByCommentId(commentId));
    }
}
