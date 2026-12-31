package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardWinnerRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardTieDecisionJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.award.repository.AwardTieDecisionJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** 동점인 상·학년의 수상팀을 MASTER 가 한 팀으로 정한다. */
@Service
@RequiredArgsConstructor
public class AwardTieDecisionService {

    private final AwardSettingJpaRepository settingRepository;
    private final AwardTieDecisionJpaRepository tieDecisionRepository;
    private final AwardResultService resultService;
    private final Clock clock;

    @Transactional
    public GetAwardResultResponse decideWinner(AuthenticatedUser user, CreateAwardWinnerRequest request) {
        requireMaster(user);
        int grade = AwardGrades.validate(request.grade());
        AwardType type = request.type();
        Long projectId = request.projectId();
        LocalDateTime now = LocalDateTime.now(clock);

        AwardRanking ranking;
        AwardResultService.BaseWinners baseWinners;
        try {
            AwardSettingJpaEntity setting = lockSetting();
            if (!resultService.getVotingStatus(setting).isWinnerFinalizable(type, now)) {
                throw AwardException.votingNotEnded();
            }
            // 동점 판정과 응답에 같은 순위·기본 수상팀을 써서 순위 계산과 확정한 수상팀 조회를 한 번만 한다
            ranking = resultService.rank(type, grade);
            baseWinners = resultService.findBaseWinners(setting, type, grade, ranking);
            List<Long> tiedProjectIds = baseWinners.tiedProjectIds();
            if (tiedProjectIds.isEmpty()) {
                throw AwardException.notTied();
            }
            if (!tiedProjectIds.contains(projectId)) {
                throw AwardException.projectNotTied();
            }

            tieDecisionRepository.findByTypeAndGrade(type, grade).ifPresentOrElse(
                    decision -> decision.changeProject(projectId, user.userId(), now),
                    () -> tieDecisionRepository.saveAndFlush(
                            AwardTieDecisionJpaEntity.of(type, grade, projectId, user.userId(), now)));
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw AwardException.tieDecisionConflict(e);
        }
        return resultService.buildResult(type, grade, ranking, baseWinners);
    }

    // 투표를 다시 열거나 수상팀을 확정하는 처리, 다른 결정·취소와 겹치지 않게 설정 행을 먼저 잠근다.
    // 설정을 저장한 적이 없으면 잠글 행이 없으므로 기본값 행을 만든다. 동시에 만들면 한쪽이 PK 충돌로 409가 된다
    private AwardSettingJpaEntity lockSetting() {
        return settingRepository.findByIdForUpdate(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(() -> settingRepository.saveAndFlush(AwardSettingJpaEntity.defaults()));
    }

    @Transactional
    public void cancelDecision(AuthenticatedUser user, AwardType type, Integer grade) {
        requireMaster(user);
        int validGrade = AwardGrades.validate(grade);
        try {
            lockSetting();
            tieDecisionRepository.deleteByTypeAndGrade(type, validGrade);
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw AwardException.tieDecisionConflict(e);
        }
    }

    /** 투표를 다시 열면 동점이 달라질 수 있어 그 상에 정해 둔 수상팀을 지운다. 설정 행을 잠근 트랜잭션에 합류한다. */
    @Transactional
    public void clear(AwardType type) {
        tieDecisionRepository.deleteByType(type);
    }

    private static void requireMaster(AuthenticatedUser user) {
        if (user.adminRole() != AdminRole.MASTER) {
            throw AwardException.resultForbidden();
        }
    }
}
