package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.score.dto.request.CreateTeacherRankVoteRequest;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoteResponse;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoterListResponse;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoterResponse;
import com.example.gifserverv2.domain.score.dto.response.GetVoteResultResponse;
import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import com.example.gifserverv2.domain.score.entity.TeacherRankVoteJpaEntity;
import com.example.gifserverv2.domain.score.exception.ScoreException;
import com.example.gifserverv2.domain.score.repository.TeacherRankVoteJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TeacherRankVoteService {

    private static final Comparator<Project> TIE_DISPLAY_ORDER = Comparator.comparing(Project::getId);
    private static final Comparator<GetTeacherRankVoterResponse> VOTER_ORDER =
            Comparator.comparing(GetTeacherRankVoterResponse::voted).reversed()
                    .thenComparing(GetTeacherRankVoterResponse::name, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(GetTeacherRankVoterResponse::userId);

    private final TeacherRankVoteJpaRepository voteRepository;
    private final ProjectRepository projectRepository;
    private final EvaluationPeriodService periodService;
    private final ScoreSupport support;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public GetTeacherRankVoteResponse getMyVote(AuthenticatedUser user, Integer grade) {
        validateVoter(user);
        int validGrade = validateGrade(grade);
        return GetTeacherRankVoteResponse.from(validGrade,
                voteRepository.findByEvaluatorIdAndGradeOrderByVoteRankAsc(user.userId(), validGrade));
    }

    @Transactional
    public GetTeacherRankVoteResponse saveMyVote(AuthenticatedUser user, CreateTeacherRankVoteRequest request) {
        validateVoter(user);
        int grade = validateGrade(request.grade());
        periodService.validateEvaluationPeriod(ScoreCategory.VOTE);

        Map<Integer, Long> picks = new LinkedHashMap<>();
        putIfPresent(picks, 1, request.first());
        putIfPresent(picks, 2, request.second());
        putIfPresent(picks, 3, request.third());

        Set<Long> projectIds = new HashSet<>(picks.values());
        if (projectIds.size() != picks.size()) {
            throw ScoreException.duplicateVoteProject();
        }
        if (!projectIds.isEmpty()) {
            validateProjectsInGrade(projectIds, grade);
        }

        Long evaluatorId = user.userId();
        LocalDateTime now = LocalDateTime.now();
        // 1등↔2등 맞바꾸기도 유니크 제약에 걸리지 않도록 행을 고치지 않고 지운 뒤 다시 넣는다.
        try {
            voteRepository.deleteByEvaluatorIdAndGrade(evaluatorId, grade);
            for (Map.Entry<Integer, Long> pick : picks.entrySet()) {
                voteRepository.save(TeacherRankVoteJpaEntity.of(evaluatorId, grade, pick.getKey(), pick.getValue(), now));
            }
            voteRepository.flush();
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw ScoreException.voteConflict(e);
        }

        return new GetTeacherRankVoteResponse(grade, picks.get(1), picks.get(2), picks.get(3));
    }

    @Transactional(readOnly = true)
    public List<GetVoteResultResponse> getResult(AuthenticatedUser user, Integer grade) {
        if (user.adminRole() != AdminRole.MASTER) {
            throw ScoreException.voteResultForbidden();
        }
        int validGrade = validateGrade(grade);
        return rankProjectsInGrade(validGrade).stream()
                .map(GetVoteResultResponse::from)
                .toList();
    }

    /**
     * 투표 가능한 선생님 전체와, 지금은 대상이 아니어도 그 학년에 표가 남은 계정을 합친다.
     * 누가 어느 팀을 골랐는지 드러나지 않도록 표에서는 evaluatorId와 createdAt만 읽는다.
     */
    @Transactional(readOnly = true)
    public GetTeacherRankVoterListResponse getVoters(AuthenticatedUser user, Integer grade) {
        if (user.adminRole() != AdminRole.MASTER) {
            throw ScoreException.voterListForbidden();
        }
        int validGrade = validateGrade(grade);

        Map<Long, LocalDateTime> lastVotedAt = new HashMap<>();
        for (TeacherRankVoteJpaEntity vote : voteRepository.findByGrade(validGrade)) {
            lastVotedAt.merge(vote.getEvaluatorId(), vote.getCreatedAt(), (a, b) -> a.isAfter(b) ? a : b);
        }

        List<UserEntity> teachers = userRepository.findAllByAdminRoleIsNotNullAndAdminRoleNotOrderByNameAscIdAsc(AdminRole.VOID);
        List<GetTeacherRankVoterResponse> voters = new ArrayList<>(teachers.size());
        Set<Long> listedIds = new HashSet<>();
        for (UserEntity teacher : teachers) {
            listedIds.add(teacher.getId());
            voters.add(toVoter(teacher.getId(), teacher.getName(), lastVotedAt.get(teacher.getId())));
        }

        Set<Long> extraIds = new HashSet<>(lastVotedAt.keySet());
        extraIds.removeAll(listedIds);
        if (!extraIds.isEmpty()) {
            Map<Long, String> names = userRepository.findAllById(extraIds).stream()
                    .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));
            for (Long id : extraIds) {
                voters.add(toVoter(id, names.get(id), lastVotedAt.get(id)));
            }
        }

        voters.sort(VOTER_ORDER);
        return GetTeacherRankVoterListResponse.from(validGrade, voters);
    }

    /**
     * 학년에 속한 모든 프로젝트를 표가 없으면 0점으로 넣어 순위를 매긴다.
     * 학년에 속하지 않게 된 프로젝트에 들어간 표는 대상 집합에 없으므로 무시된다.
     */
    @Transactional(readOnly = true)
    public List<RankedEntry<Project>> rankProjectsInGrade(int grade) {
        List<Project> projects = projectRepository.findByGrade(grade);
        Map<Long, VoteTally> tallies = tallyByProject(grade);
        return VoteRanking.rank(projects,
                p -> tallies.getOrDefault(p.getId(), VoteTally.empty()),
                TIE_DISPLAY_ORDER);
    }

    @Transactional(readOnly = true)
    public Map<Long, VoteTally> tallyByProject(Integer grade) {
        List<TeacherRankVoteJpaEntity> votes = (grade == null) ? voteRepository.findAll() : voteRepository.findByGrade(grade);
        Map<Long, VoteTally> tallies = new HashMap<>();
        for (TeacherRankVoteJpaEntity vote : votes) {
            tallies.compute(vote.getProjectId(),
                    (id, tally) -> (tally == null ? VoteTally.empty() : tally).plus(vote.getVoteRank()));
        }
        return tallies;
    }

    private void validateProjectsInGrade(Set<Long> projectIds, int grade) {
        List<Project> found = projectRepository.findAllById(projectIds);
        if (found.size() != projectIds.size()) {
            throw ScoreException.projectNotFound();
        }
        Set<Long> gradeProjectIds = projectRepository.findByGrade(grade).stream()
                .map(Project::getId)
                .collect(Collectors.toSet());
        if (!gradeProjectIds.containsAll(projectIds)) {
            throw ScoreException.projectNotInGrade();
        }
    }

    private void validateVoter(AuthenticatedUser user) {
        support.validateEvaluator(user, u -> u.adminRole() != null, "순위 투표 권한이 없습니다.");
    }

    private static int validateGrade(Integer grade) {
        if (grade == null || (grade != 1 && grade != 2)) {
            throw ScoreException.invalidGrade();
        }
        return grade;
    }

    private static GetTeacherRankVoterResponse toVoter(Long userId, String name, LocalDateTime votedAt) {
        return new GetTeacherRankVoterResponse(userId, name, votedAt != null, votedAt);
    }

    private static void putIfPresent(Map<Integer, Long> picks, int voteRank, Long projectId) {
        if (projectId != null) {
            picks.put(voteRank, projectId);
        }
    }
}
