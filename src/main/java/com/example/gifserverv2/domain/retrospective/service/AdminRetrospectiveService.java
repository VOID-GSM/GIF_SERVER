package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedRetrospectivePageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveReportJpaEntity;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveReportJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminRetrospectiveService {

    private static final int MAX_PAGE_SIZE = 50;

    private final RetrospectiveRepository retrospectiveRepository;
    private final RetrospectiveReportJpaRepository reportRepository;
    private final UserRepository userRepository;
    private final RetrospectiveService retrospectiveService;

    @Transactional(readOnly = true)
    public GetReportedRetrospectivePageResponse getReportedRetrospectives(AuthenticatedUser caller, int page, int size) {
        requireVoid(caller);
        int safePage = Math.max(page, 1) - 1;
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Long> ids = reportRepository.findReportedRetrospectiveIds(PageRequest.of(safePage, safeSize));

        Map<Long, Retrospective> retrospectives = retrospectiveRepository.findAllById(ids.getContent()).stream()
                .collect(Collectors.toMap(Retrospective::getId, Function.identity()));
        Map<Long, List<RetrospectiveReportJpaEntity>> reports =
                reportRepository.findAllByRetrospectiveIdInOrderByIdDesc(ids.getContent()).stream()
                        .collect(Collectors.groupingBy(RetrospectiveReportJpaEntity::getRetrospectiveId));

        Set<Long> userIds = new HashSet<>();
        retrospectives.values().forEach(r -> userIds.add(r.getUserId()));
        reports.values().forEach(list -> list.forEach(r -> userIds.add(r.getReporterId())));
        Map<Long, String> userNames = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));

        List<GetReportedRetrospectiveResponse> content = ids.getContent().stream()
                .map(id -> GetReportedRetrospectiveResponse.from(retrospectives.get(id), reports.get(id), userNames))
                .toList();
        return GetReportedRetrospectivePageResponse.of(content, ids);
    }

    @Transactional
    public void hide(AuthenticatedUser caller, Long id) {
        requireVoid(caller);
        findPublished(id).hide();
    }

    @Transactional
    public void unhide(AuthenticatedUser caller, Long id) {
        requireVoid(caller);
        findPublished(id).unhide();
    }

    @Transactional
    public void delete(AuthenticatedUser caller, Long id) {
        requireVoid(caller);
        retrospectiveService.deleteWithRelations(findPublished(id));
    }

    private Retrospective findPublished(Long id) {
        return retrospectiveRepository.findByIdForUpdate(id)
                .filter(r -> !r.isDraft())
                .orElseThrow(RetrospectiveException::notFound);
    }

    private static void requireVoid(AuthenticatedUser caller) {
        if (caller == null || caller.adminRole() != AdminRole.VOID) {
            throw RetrospectiveException.reportManageForbidden();
        }
    }
}
