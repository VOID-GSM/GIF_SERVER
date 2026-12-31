package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardVoteRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardCandidateResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardVoteResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.entity.AwardVoteJpaEntity;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardVoteJpaRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.ExternalProfileGuard;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class AwardVoteService {

    private static final Set<AdminRole> TEACHER_VOTER_ROLES =
            Set.of(AdminRole.MAJOR_TEACHER, AdminRole.GENERAL_TEACHER, AdminRole.MASTER);

    private final AwardVoteJpaRepository voteRepository;
    private final AwardSettingService settingService;
    private final AwardResultService resultService;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final ExternalProfileGuard externalProfileGuard;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<GetAwardCandidateResponse> getCandidates(AuthenticatedUser user, Integer grade) {
        int validGrade = AwardGrades.validate(grade);
        Set<Long> myProjectIds = new HashSet<>(projectMemberRepository.findProjectIdsByUserId(user.userId()));
        return projectRepository.findByGrade(validGrade).stream()
                .sorted(Comparator.comparing(Project::getId))
                .map(p -> GetAwardCandidateResponse.from(p, validGrade, myProjectIds.contains(p.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public GetAwardVoteResponse getMyVote(AuthenticatedUser user) {
        return buildVoteResponse(user, resultService.getVotingStatus(settingService.loadOrDefault()), LocalDateTime.now(clock));
    }

    /**
     * 검사 순서: 투표 가능한 계정 → 계정 유형 허용 → 기간 → 상 사용·결과 공지 → 프로젝트 존재·학년 → 자기 팀 → 다른 상에 고른 팀 → 외부 사용자 프로필.
     */
    @Transactional
    public GetAwardVoteResponse saveMyVote(AuthenticatedUser user, CreateAwardVoteRequest request) {
        int grade = AwardGrades.validate(request.grade());
        AwardType type = request.type();
        Long projectId = request.projectId();

        if (!isAllowedVoter(user)) {
            throw AwardException.voterNotAllowed();
        }
        // 두 상의 투표가 동시에 들어와도 같은 팀 검사를 지나치지 못하게 사용자 행을 잠근다.
        // MySQL(REPEATABLE READ)은 첫 일반 조회 때 읽을 시점이 정해지므로 다른 조회보다 먼저 잠가야 앞 요청의 표가 보인다
        userRepository.findByIdForUpdate(user.userId());
        AccountType accountType = voterTypeOf(user);
        AwardSettingJpaEntity setting = settingService.loadOrDefault();
        if (!setting.isVoterEnabled(accountType)) {
            throw AwardException.voterTypeDisabled();
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!setting.isVotingOpen(now)) {
            throw AwardException.outOfVotingPeriod();
        }
        AwardVotingStatus votingStatus = resultService.getVotingStatus(setting);
        if (!votingStatus.acceptsVotes(type)) {
            throw AwardException.awardTypeDisabled();
        }
        if (!projectRepository.existsById(projectId)) {
            throw AwardException.projectNotFound();
        }
        boolean inGrade = projectRepository.findByGrade(grade).stream()
                .anyMatch(p -> p.getId().equals(projectId));
        if (!inGrade) {
            throw AwardException.projectNotInGrade();
        }
        if (projectMemberRepository.existsByProjectIdAndUserId(projectId, user.userId())) {
            throw AwardException.ownTeamVote();
        }
        if (votedForOtherAward(user.userId(), type, projectId, votingStatus)) {
            throw AwardException.sameTeamVote();
        }
        externalProfileGuard.requireCompletedProfile(user);

        // 기존 행 갱신은 유니크 키가 바뀌지 않아 충돌하지 않는다. 첫 투표가 동시에 두 번 들어온 경우만 flush 에서 유니크 위반이 난다.
        try {
            Optional<AwardVoteJpaEntity> existing = voteRepository.findByUserIdAndTypeAndGrade(user.userId(), type, grade);
            if (existing.isPresent()) {
                existing.get().changeProject(projectId, accountType, now);
            } else {
                voteRepository.save(AwardVoteJpaEntity.of(user.userId(), accountType, type, grade, projectId, now));
            }
            voteRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw AwardException.voteConflict(e);
        }

        return buildVoteResponse(user, votingStatus, now);
    }

    // 꺼졌거나 결과가 공지된 상의 표는 사용자가 바꿀 수 없어서, 그 표 때문에 투표가 막히지 않게 뺀다
    private boolean votedForOtherAward(Long userId, AwardType type, Long projectId, AwardVotingStatus votingStatus) {
        return voteRepository.findByUserId(userId).stream()
                .filter(vote -> vote.getType() != type && votingStatus.acceptsVotes(vote.getType()))
                .anyMatch(vote -> vote.getProjectId().equals(projectId));
    }

    private GetAwardVoteResponse buildVoteResponse(AuthenticatedUser user, AwardVotingStatus votingStatus, LocalDateTime now) {
        AwardSettingJpaEntity setting = votingStatus.setting();
        Map<AwardType, Map<Integer, Long>> votes = new EnumMap<>(AwardType.class);
        for (AwardType type : AwardType.values()) {
            votes.put(type, new TreeMap<>());
        }
        for (AwardVoteJpaEntity vote : voteRepository.findByUserId(user.userId())) {
            votes.get(vote.getType()).put(vote.getGrade(), vote.getProjectId());
        }

        List<AwardType> enabledTypes = Arrays.stream(AwardType.values())
                .filter(votingStatus::acceptsVotes)
                .toList();
        AccountType accountType = voterTypeOf(user);
        boolean voterEnabled = isAllowedVoter(user) && setting.isVoterEnabled(accountType);
        return GetAwardVoteResponse.of(new LinkedHashMap<>(votes), enabledTypes, setting.getEffectiveStartAt(now),
                votingStatus.closesAt(now), votingStatus.isOpen(now), accountType, voterEnabled);
    }

    private static AccountType voterTypeOf(AuthenticatedUser user) {
        return switch (user.role()) {
            case USER -> AccountType.STUDENT;
            case ADMIN -> AccountType.TEACHER;
            case EXTERNAL -> AccountType.EXTERNAL;
        };
    }

    /** 개발팀(VOID)·세부 역할 없는 관리자는 결과에 영향을 주지 않도록 투표할 수 없다(#350 평가자 정책과 같음). */
    private static boolean isAllowedVoter(AuthenticatedUser user) {
        return switch (user.role()) {
            case ADMIN -> user.adminRole() != null && TEACHER_VOTER_ROLES.contains(user.adminRole());
            case USER, EXTERNAL -> true;
        };
    }
}
