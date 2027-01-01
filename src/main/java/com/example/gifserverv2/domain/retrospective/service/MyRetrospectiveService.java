package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.engagement.service.LikeUserReader;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.retrospective.repository.TargetCount;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 마이페이지의 활동 기록 댓글 목록. 기록은 지금 댓글을 볼 수 있는 것만 대상으로 한다. */
@Service
@RequiredArgsConstructor
public class MyRetrospectiveService {

    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;

    @Transactional(readOnly = true)
    public GetMyRetrospectiveCommentPageResponse getMyComments(Long userId, int page, int size) {
        Page<RetrospectiveCommentJpaEntity> comments = commentRepository.findMine(
                userId, RetrospectiveVisibility.PUBLIC, LikeUserReader.pageOf(page, size));
        Map<Long, Retrospective> retrospectives = findRetrospectives(
                comments.map(RetrospectiveCommentJpaEntity::getRetrospectiveId).toSet());
        Map<Long, Long> likeCounts = countCommentLikes(comments.map(RetrospectiveCommentJpaEntity::getId).toSet());
        return GetMyRetrospectiveCommentPageResponse.from(comments.map(c -> GetMyRetrospectiveCommentResponse.from(
                c, retrospectives.get(c.getRetrospectiveId()), likeCounts.getOrDefault(c.getId(), 0L))));
    }

    private Map<Long, Retrospective> findRetrospectives(Collection<Long> retrospectiveIds) {
        return retrospectiveRepository.findAllById(retrospectiveIds).stream()
                .collect(Collectors.toMap(Retrospective::getId, Function.identity()));
    }

    private Map<Long, Long> countCommentLikes(Set<Long> commentIds) {
        if (commentIds.isEmpty()) {
            return Map.of();
        }
        return commentLikeRepository.countByCommentIdIn(commentIds).stream()
                .collect(Collectors.toMap(TargetCount::getTargetId, TargetCount::getTotal));
    }
}
