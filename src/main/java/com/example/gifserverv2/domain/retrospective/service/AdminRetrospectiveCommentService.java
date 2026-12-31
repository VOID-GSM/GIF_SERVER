package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedCommentResponse;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentReportJpaEntity;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentReportJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminRetrospectiveCommentService {

    private static final int MAX_PAGE_SIZE = 50;

    private final RetrospectiveCommentJpaRepository commentRepository;
    private final RetrospectiveCommentReportJpaRepository reportRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public GetReportedCommentPageResponse getReportedComments(AuthenticatedUser caller, int page, int size) {
        requireVoid(caller);
        int safePage = Math.max(page, 1) - 1;
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Long> commentIds = reportRepository.findReportedCommentIds(PageRequest.of(safePage, safeSize));

        Map<Long, RetrospectiveCommentJpaEntity> comments = commentRepository.findAllById(commentIds.getContent()).stream()
                .collect(Collectors.toMap(RetrospectiveCommentJpaEntity::getId, c -> c));
        Map<Long, List<RetrospectiveCommentReportJpaEntity>> reports =
                reportRepository.findAllByCommentIdInOrderByIdDesc(commentIds.getContent()).stream()
                        .collect(Collectors.groupingBy(RetrospectiveCommentReportJpaEntity::getCommentId));

        List<Long> reporterIds = reports.values().stream()
                .flatMap(List::stream)
                .map(RetrospectiveCommentReportJpaEntity::getReporterId)
                .distinct()
                .toList();
        Map<Long, String> reporterNames = userRepository.findAllById(reporterIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));

        List<GetReportedCommentResponse> content = commentIds.getContent().stream()
                .map(id -> GetReportedCommentResponse.from(comments.get(id), reports.get(id), reporterNames))
                .toList();
        return GetReportedCommentPageResponse.of(content, commentIds);
    }

    @Transactional
    public void hide(AuthenticatedUser caller, Long commentId) {
        requireVoid(caller);
        findActive(commentId).hide();
    }

    @Transactional
    public void unhide(AuthenticatedUser caller, Long commentId) {
        requireVoid(caller);
        findActive(commentId).unhide();
    }

    @Transactional
    public void delete(AuthenticatedUser caller, Long commentId) {
        requireVoid(caller);
        findActive(commentId).softDelete();
    }

    private static void requireVoid(AuthenticatedUser caller) {
        if (caller == null || caller.adminRole() != AdminRole.VOID) {
            throw RetrospectiveException.commentManageForbidden();
        }
    }

    private RetrospectiveCommentJpaEntity findActive(Long commentId) {
        return commentRepository.findById(commentId)
                .filter(c -> !c.isDeleted())
                .orElseThrow(RetrospectiveException::commentNotFound);
    }
}
