package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserPageResponse;
import com.example.gifserverv2.domain.engagement.service.LikeUserReader;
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
public class RetrospectiveLikeUserService {

    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveLikeJpaRepository likeRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    private final LikeUserReader likeUserReader;

    @Transactional(readOnly = true)
    public GetLikeUserPageResponse getLikeUsers(Long userId, Long retrospectiveId, Integer page, Integer size) {
        Retrospective retrospective = findPublished(retrospectiveId);
        if (!retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.likeUsersForbidden();
        }
        return likeUserReader.read(
                likeRepository.findAllByRetrospectiveIdOrderByCreatedAtDescIdDesc(retrospectiveId, LikeUserReader.pageOf(page, size)),
                RetrospectiveLikeJpaEntity::getUserId, RetrospectiveLikeJpaEntity::getCreatedAt);
    }

    @Transactional(readOnly = true)
    public GetLikeUserPageResponse getCommentLikeUsers(Long userId, Long retrospectiveId, Long commentId,
                                                       Integer page, Integer size) {
        findPublished(retrospectiveId);
        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId)
                .filter(c -> c.getRetrospectiveId().equals(retrospectiveId) && c.isVisible())
                .orElseThrow(RetrospectiveException::commentNotFound);
        if (!comment.isOwnedBy(userId)) {
            throw RetrospectiveException.likeUsersForbidden();
        }
        return likeUserReader.read(
                commentLikeRepository.findAllByCommentIdOrderByCreatedAtDescIdDesc(commentId, LikeUserReader.pageOf(page, size)),
                RetrospectiveCommentLikeJpaEntity::getUserId, RetrospectiveCommentLikeJpaEntity::getCreatedAt);
    }

    private Retrospective findPublished(Long retrospectiveId) {
        return retrospectiveRepository.findById(retrospectiveId)
                .filter(r -> !r.isDraft())
                .orElseThrow(RetrospectiveException::notFound);
    }
}
