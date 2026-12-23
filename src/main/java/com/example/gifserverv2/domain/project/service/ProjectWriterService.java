package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.dto.request.CreateProjectRequest;
import com.example.gifserverv2.domain.project.dto.request.TransferLeaderRequest;
import com.example.gifserverv2.domain.project.dto.request.UpdateProjectRequest;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.event.ProjectTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.student.repository.TeamJoinRequestRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectWriterService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final TeamJoinRequestRepository teamJoinRequestRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ProjectLogoStorageService projectLogoStorageService;

    public record CreatedProject(Long projectId, String projectName) {}

    public record ProjectMutationResult(String projectName) {}

    public record MemberReconciliation(List<Long> addedMemberIds, List<Long> removedMemberIds) {}

    public record ProjectUpdateResult(String projectName, MemberReconciliation reconciliation) {}

    public record LeaderTransferResult(
            List<Long> memberUserIds,
            List<Long> teacherIds,
            String projectName,
            String newLeaderName,
            String masterName
    ) {}

    @Transactional
    public CreatedProject createProject(Long userId, CreateProjectRequest request) {
        validateCreator(userId);
        List<Long> memberIds = request.memberIds() == null ? List.of() : request.memberIds().stream()
                .filter(id -> !id.equals(userId))
                .distinct()
                .toList();
        validateJoinableStudents(memberIds);

        Project project = Project.builder()
                .name(request.name())
                .teamName(request.teamName())
                .description(request.description())
                .grade(request.grade())
                .logo(saveLogoUntilRollback(request.logo()))
                .build();

        Project savedProject = projectRepository.save(project);

        ProjectMember leader = ProjectMember.builder()
                .project(savedProject)
                .userId(userId)
                .role(ClientRole.LEADER)
                .build();
        projectMemberRepository.save(leader);

        List<ProjectMember> members = memberIds.stream()
                .map(memberId -> ProjectMember.builder()
                        .project(savedProject)
                        .userId(memberId)
                        .role(ClientRole.MEMBER)
                        .build())
                .toList();
        projectMemberRepository.saveAll(members);

        // 관리자 팀 배정 요청을 기다리던 학생이 이 경로로 팀에 들어가면 그 요청은 더는 수락할 수 없다. (#136)
        List<Long> joinedUserIds = new ArrayList<>();
        joinedUserIds.add(userId);
        joinedUserIds.addAll(memberIds);
        teamJoinRequestRepository.cancelPendingByUserIds(joinedUserIds);

        requestTranslationIfDescribed(savedProject);
        return new CreatedProject(savedProject.getId(), savedProject.getName());
    }

    @Transactional
    public void setLogo(Long projectId, String logoUrl) {
        Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);
        project.updateLogo(logoUrl);
    }

    // 이름·설명·학년·팀원·로고를 한 트랜잭션에서 바꿔, 중간에 실패하면 아무것도 바뀌지 않게 한다.
    @Transactional
    public ProjectUpdateResult updateProject(Long projectId, Long userId, UpdateProjectRequest request, MultipartFile logo) {
        ProjectMutationResult coreResult = updateCoreFields(projectId, userId, request);

        MemberReconciliation reconciliation = new MemberReconciliation(List.of(), List.of());
        if (request.getAddMemberIds() != null || request.getRemoveMemberIds() != null) {
            reconciliation = reconcileMembers(projectId, request.getAddMemberIds(), request.getRemoveMemberIds());
        }

        if (logo != null && !logo.isEmpty()) {
            Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);
            String oldLogoUrl = project.getLogo();
            project.updateLogo(saveLogoUntilRollback(logo));
            deleteLogoAfterCommit(oldLogoUrl);
        }

        return new ProjectUpdateResult(coreResult.projectName(), reconciliation);
    }

    @Transactional(readOnly = true)
    public String prepareLogoUpload(Long projectId, Long userId) {
        Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);
        validateMember(projectId, userId);
        return project.getLogo();
    }

    @Transactional
    public ProjectMutationResult updateCoreFields(Long projectId, Long userId, UpdateProjectRequest request) {
        Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);
        ProjectMember member = validateMember(projectId, userId);
        if (changesLeaderOnlyFields(project, request) && member.getRole() != ClientRole.LEADER) {
            throw ProjectException.notLeader();
        }

        boolean summaryAffected = false;

        if (request.getName() != null) {
            project.updateName(request.getName());
            summaryAffected = true;
        }
        if (request.getDescription() != null) {
            project.updateDescription(request.getDescription());
            summaryAffected = true;
            requestTranslationIfDescribed(project);
        }
        if (request.getGrade() != null) {
            project.updateGrade(request.getGrade());
        }

        if (summaryAffected) {
            project.clearAiSummary();
        }

        return new ProjectMutationResult(project.getName());
    }

    // 커밋된 뒤 소개의 일본어 번역을 만든다. (ProjectTranslationService)
    private void requestTranslationIfDescribed(Project project) {
        if (project.getDescription() != null && !project.getDescription().isBlank()) {
            eventPublisher.publishEvent(new ProjectTranslationRequestedEvent(project.getId()));
        }
    }

    @Transactional
    public MemberReconciliation reconcileMembers(Long projectId, List<Long> addMemberIds, List<Long> removeMemberIds) {
        Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);

        List<ProjectMember> currentMembers = projectMemberRepository.findAllByProjectId(projectId);
        Map<Long, ProjectMember> memberMap = currentMembers.stream()
                .collect(Collectors.toMap(ProjectMember::getUserId, member -> member));

        List<Long> addedIds = new ArrayList<>();
        if (addMemberIds != null) {
            List<Long> distinctAddIds = addMemberIds.stream().distinct().toList();
            for (Long memberId : distinctAddIds) {
                if (memberMap.containsKey(memberId)) {
                    throw ProjectException.alreadyMember();
                }
            }
            validateJoinableStudents(distinctAddIds);
            for (Long memberId : distinctAddIds) {
                ProjectMember newMember = ProjectMember.builder()
                        .project(project)
                        .userId(memberId)
                        .role(ClientRole.MEMBER)
                        .build();
                projectMemberRepository.save(newMember);
                memberMap.put(memberId, newMember);
                addedIds.add(memberId);
            }
        }

        List<Long> removedIds = new ArrayList<>();
        if (removeMemberIds != null) {
            for (Long memberId : removeMemberIds) {
                ProjectMember member = memberMap.get(memberId);
                if (member == null) {
                    throw ProjectException.notMember();
                }
                if (member.getRole() == ClientRole.LEADER) {
                    throw ProjectException.cannotRemoveLeader();
                }
                projectMemberRepository.delete(member);
                memberMap.remove(memberId);
                removedIds.add(memberId);
            }
        }

        // 관리자 팀 배정 요청을 기다리던 학생이 이 경로로 팀에 들어가면 그 요청은 더는 수락할 수 없다. (#136)
        teamJoinRequestRepository.cancelPendingByUserIds(addedIds);

        return new MemberReconciliation(addedIds, removedIds);
    }

    @Transactional
    public LeaderTransferResult transferLeader(Long projectId, Long userId, TransferLeaderRequest request) {
        UserEntity masterUser = userRepository.findById(userId)
                .orElseThrow(() -> new ProjectException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));
        if (masterUser.getAdminRole() != AdminRole.MASTER) {
            throw new ProjectException(HttpStatus.FORBIDDEN, "팀장 양도 권한이 없습니다. (Master 선생님 전용)");
        }

        Project project = projectRepository.findById(projectId).orElseThrow(ProjectException::notFound);

        ProjectMember currentLeader = projectMemberRepository.findByProjectIdAndRole(projectId, ClientRole.LEADER)
                .orElseThrow(() -> new ProjectException(HttpStatus.NOT_FOUND, "해당 프로젝트에 팀장이 존재하지 않습니다."));

        ProjectMember newLeader = projectMemberRepository.findByProjectIdAndUserId(projectId, request.newLeaderUserId())
                .orElseThrow(() -> new ProjectException(HttpStatus.NOT_FOUND, "새로운 팀장 대상자가 프로젝트의 멤버가 아닙니다."));

        if (currentLeader.getUserId().equals(newLeader.getUserId())) {
            throw new ProjectException(HttpStatus.BAD_REQUEST, "대상자는 이미 해당 프로젝트의 팀장입니다.");
        }

        boolean isAlreadyLeaderElsewhere = projectMemberRepository.existsByUserIdAndRole(newLeader.getUserId(), ClientRole.LEADER);
        if (isAlreadyLeaderElsewhere) {
            throw new ProjectException(HttpStatus.CONFLICT, "대상자는 이미 다른 프로젝트의 팀장으로 지정되어 있습니다.");
        }

        currentLeader.changeRole(ClientRole.MEMBER);
        newLeader.changeRole(ClientRole.LEADER);

        String newLeaderName = userRepository.findById(request.newLeaderUserId())
                .map(UserEntity::getName)
                .orElse("유저");

        List<Long> memberUserIds = projectMemberRepository.findUserIdsByProjectId(projectId);
        List<Long> teacherIds = userRepository.findAllByAdminRoleIsNotNull().stream()
                .map(UserEntity::getId)
                .toList();

        return new LeaderTransferResult(memberUserIds, teacherIds, project.getName(), newLeaderName, masterUser.getName());
    }

    private ProjectMember validateMember(Long projectId, Long userId) {
        return projectMemberRepository.findByProjectIdAndUserId(projectId, userId)
                .orElseThrow(ProjectException::notMember);
    }

    // 프론트는 학년을 바꾸지 않아도 기존 값을 함께 보내므로, 학년은 값이 달라질 때만 팀장인지 확인한다.
    private void validateCreator(Long userId) {
        UserEntity creator = userRepository.findById(userId)
                .orElseThrow(() -> ProjectException.userNotFound(userId));
        if (!isStudent(creator)) {
            throw ProjectException.creatorNotStudent();
        }
        if (projectMemberRepository.existsByUserId(userId)) {
            throw ProjectException.alreadyInProject();
        }
    }

    // 학생은 한 프로젝트에만 소속된다. (TeamJoinRequestService, AdminStudentService 와 같은 규칙)
    private void validateJoinableStudents(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        List<UserEntity> users = userRepository.findAllById(userIds);
        Set<Long> foundIds = users.stream().map(UserEntity::getId).collect(Collectors.toSet());
        for (Long userId : userIds) {
            if (!foundIds.contains(userId)) {
                throw ProjectException.userNotFound(userId);
            }
        }
        if (users.stream().anyMatch(user -> !isStudent(user))) {
            throw ProjectException.memberNotStudent();
        }
        if (!projectMemberRepository.findAllByUserIdIn(userIds).isEmpty()) {
            throw ProjectException.memberInOtherProject();
        }
    }

    private static boolean isStudent(UserEntity user) {
        return user.getAdminRole() == null && user.getRole() == Role.USER;
    }

    // 트랜잭션이 롤백되면 방금 저장한 로고 파일을 지운다.
    private String saveLogoUntilRollback(MultipartFile logo) {
        if (logo == null || logo.isEmpty()) {
            return null;
        }
        String logoUrl = projectLogoStorageService.save(logo);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    projectLogoStorageService.delete(logoUrl);
                }
            }
        });
        return logoUrl;
    }

    private void deleteLogoAfterCommit(String logoUrl) {
        if (logoUrl == null || logoUrl.isBlank()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                projectLogoStorageService.delete(logoUrl);
            }
        });
    }

    private boolean changesLeaderOnlyFields(Project project, UpdateProjectRequest request) {
        boolean changesMembers = !CollectionUtils.isEmpty(request.getAddMemberIds())
                || !CollectionUtils.isEmpty(request.getRemoveMemberIds());
        boolean changesGrade = request.getGrade() != null && !request.getGrade().equals(project.getGrade());
        return changesMembers || changesGrade;
    }
}
