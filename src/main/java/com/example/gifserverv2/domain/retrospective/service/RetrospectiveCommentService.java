package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.dto.request.CreateCommentReportRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveCommentRequest;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentReportJpaEntity;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.TargetCount;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RetrospectiveCommentService {

    private static final int MAX_AUTHOR_NAME_LENGTH = 50;
    private static final Duration RATE_WINDOW = Duration.ofMinutes(1);
    private static final int RATE_LIMIT = 5;
    private static final int MAX_PAGE_SIZE = 50;

    private final RetrospectiveAccessGuard accessGuard;
    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    private final RetrospectiveCommentReportJpaRepository reportRepository;
    private final UserRepository userRepository;
    private final RetrospectiveReactionNotifier reactionNotifier;

    /** lastId 보다 먼저 쓴 댓글을 최신순으로 준다. lastId 가 null 이면 가장 최근 댓글부터다. */
    @Transactional(readOnly = true)
    public GetRetrospectiveCommentPageResponse getComments(Long userId, Long retrospectiveId, Long lastId, int size) {
        accessGuard.requireReadable(userId, retrospectiveId);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        // 하나 더 읽어서 다음 댓글이 있는지 판단한다
        List<RetrospectiveCommentJpaEntity> fetched = commentRepository.findVisibleBefore(
                retrospectiveId, lastId, PageRequest.of(0, safeSize + 1));
        boolean hasNext = fetched.size() > safeSize;
        List<RetrospectiveCommentJpaEntity> comments = hasNext ? fetched.subList(0, safeSize) : fetched;

        return GetRetrospectiveCommentPageResponse.of(toResponses(comments, userId),
                commentRepository.countByRetrospectiveIdAndHiddenFalseAndDeletedAtIsNull(retrospectiveId), hasNext);
    }

    @Transactional
    public GetRetrospectiveCommentResponse createComment(Long userId, Long retrospectiveId,
                                                         CreateRetrospectiveCommentRequest request) {
        accessGuard.lockReadable(userId, retrospectiveId);
        if (commentRepository.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(RATE_WINDOW)) >= RATE_LIMIT) {
            throw RetrospectiveException.tooManyComments();
        }
        UserEntity author = userRepository.findById(userId).orElseThrow(RetrospectiveException::userNotFound);
        RetrospectiveCommentJpaEntity saved = commentRepository.save(new RetrospectiveCommentJpaEntity(
                retrospectiveId, userId, authorNameOf(author), request.content().trim()));
        reactionNotifier.notifyCommented(retrospectiveId, saved);
        return GetRetrospectiveCommentResponse.from(saved, author, userId, 0, false);
    }

    /** 기록이 비공개로 바뀐 뒤에도 자기 댓글은 지울 수 있게 기록 공개 여부는 보지 않는다. */
    @Transactional
    public void deleteComment(Long userId, boolean isAdmin, Long retrospectiveId, Long commentId) {
        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId)
                .filter(c -> c.getRetrospectiveId().equals(retrospectiveId) && !c.isDeleted())
                .orElseThrow(RetrospectiveException::commentNotFound);
        if (!isAdmin && !comment.isOwnedBy(userId)) {
            throw RetrospectiveException.commentForbidden();
        }
        comment.softDelete();
    }

    @Transactional
    public void reportComment(Long userId, Long retrospectiveId, Long commentId, CreateCommentReportRequest request) {
        accessGuard.lockReadable(userId, retrospectiveId);
        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId)
                .filter(c -> c.getRetrospectiveId().equals(retrospectiveId) && c.isVisible())
                .orElseThrow(RetrospectiveException::commentNotFound);
        if (comment.isOwnedBy(userId)) {
            throw RetrospectiveException.cannotReportOwnComment();
        }
        if (reportRepository.existsByCommentIdAndReporterId(commentId, userId)) {
            throw RetrospectiveException.alreadyReported();
        }
        String detail = request.detail() == null || request.detail().isBlank() ? null : request.detail().trim();
        reportRepository.save(new RetrospectiveCommentReportJpaEntity(commentId, userId, request.reason(), detail));
    }

    private List<GetRetrospectiveCommentResponse> toResponses(List<RetrospectiveCommentJpaEntity> comments, Long userId) {
        if (comments.isEmpty()) {
            return List.of();
        }
        List<Long> commentIds = comments.stream().map(RetrospectiveCommentJpaEntity::getId).toList();
        Set<Long> authorIds = comments.stream().map(RetrospectiveCommentJpaEntity::getUserId).collect(Collectors.toSet());
        Map<Long, UserEntity> authors = userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));
        Map<Long, Long> likeCounts = commentLikeRepository.countByCommentIdIn(commentIds).stream()
                .collect(Collectors.toMap(TargetCount::getTargetId, TargetCount::getTotal));
        Set<Long> likedIds = new HashSet<>(commentLikeRepository.findLikedCommentIds(userId, commentIds));

        return comments.stream()
                .map(c -> GetRetrospectiveCommentResponse.from(c, authors.get(c.getUserId()), userId,
                        likeCounts.getOrDefault(c.getId(), 0L), likedIds.contains(c.getId())))
                .toList();
    }

    // Google 표시 이름은 컬럼 길이(50자)보다 길 수 있다
    private static String authorNameOf(UserEntity author) {
        String name = author.getName();
        return name.length() > MAX_AUTHOR_NAME_LENGTH ? name.substring(0, MAX_AUTHOR_NAME_LENGTH) : name;
    }
}
