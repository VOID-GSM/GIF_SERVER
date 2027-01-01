package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.engagement.service.LikeUserReader;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.retrospective.repository.TargetCount;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 마이페이지의 내가 쓴·좋아요한 활동 기록 댓글 목록. 기록은 지금 댓글을 볼 수 있는 것만 대상으로 한다. */
@Service
@RequiredArgsConstructor
public class MyRetrospectiveService {

    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    private final UserRepository userRepository;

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

    @Transactional(readOnly = true)
    public GetMyLikedRetrospectiveCommentPageResponse getMyLikedComments(Long userId, int page, int size) {
        Page<RetrospectiveCommentLikeJpaEntity> likes = commentLikeRepository.findMine(
                userId, RetrospectiveVisibility.PUBLIC, LikeUserReader.pageOf(page, size));
        Set<Long> commentIds = likes.map(RetrospectiveCommentLikeJpaEntity::getCommentId).toSet();
        Map<Long, RetrospectiveCommentJpaEntity> comments = commentRepository.findAllById(commentIds).stream()
                .collect(Collectors.toMap(RetrospectiveCommentJpaEntity::getId, Function.identity()));
        Map<Long, Retrospective> retrospectives = findRetrospectives(comments.values().stream()
                .map(RetrospectiveCommentJpaEntity::getRetrospectiveId).collect(Collectors.toSet()));
        Map<Long, UserEntity> authors = userRepository.findAllById(comments.values().stream()
                        .map(RetrospectiveCommentJpaEntity::getUserId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<Long, Long> likeCounts = countCommentLikes(commentIds);
        return GetMyLikedRetrospectiveCommentPageResponse.from(likes.map(l -> {
            RetrospectiveCommentJpaEntity comment = comments.get(l.getCommentId());
            return GetMyLikedRetrospectiveCommentResponse.from(l, comment, authors.get(comment.getUserId()),
                    retrospectives.get(comment.getRetrospectiveId()), likeCounts.getOrDefault(l.getCommentId(), 0L));
        }));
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
