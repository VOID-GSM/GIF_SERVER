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

        try {
            AwardSettingJpaEntity setting = lockSetting();
            if (!setting.isWinnerFinalizable(now)) {
                throw AwardException.votingNotEnded();
            }
            List<Long> tiedProjectIds = resultService.findTiedProjectIds(type, grade);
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
        return resultService.getResult(user, type, grade);
    }

    // 투표를 다시 열거나 수상팀을 확정하는 처리와 겹치지 않게 설정 행을 먼저 잠근다.
    // 설정을 저장한 적이 없으면 잠글 행이 없으므로 기본값 행을 만든다. 동시에 만들면 한쪽이 PK 충돌로 409가 된다
    private AwardSettingJpaEntity lockSetting() {
        return settingRepository.findByIdForUpdate(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(() -> settingRepository.saveAndFlush(AwardSettingJpaEntity.defaults()));
    }

    @Transactional
    public void cancelDecision(AuthenticatedUser user, AwardType type, Integer grade) {
        requireMaster(user);
        tieDecisionRepository.deleteByTypeAndGrade(type, AwardGrades.validate(grade));
    }

    private static void requireMaster(AuthenticatedUser user) {
        if (user.adminRole() != AdminRole.MASTER) {
            throw AwardException.resultForbidden();
        }
    }
}
