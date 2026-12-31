package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardSettingResponse;
import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.exception.AwardException;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AwardSettingService {

    private final AwardSettingJpaRepository settingRepository;
    private final AwardResultService resultService;
    private final AwardTieDecisionService tieDecisionService;
    private final Clock clock;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public GetAwardSettingResponse getSettings(AuthenticatedUser user) {
        requireMaster(user);
        AwardSettingJpaEntity setting = loadOrDefault();
        LocalDateTime now = LocalDateTime.now(clock);
        return GetAwardSettingResponse.from(setting, now, resultService.getVotingStatus(setting).isOpen(now));
    }

    /**
     * 설정 행이 없으면 저장하지 않은 기본값(모두 꺼짐)을 돌려준다. 조회는 행을 만들지 않는다.
     */
    @Transactional(readOnly = true)
    public AwardSettingJpaEntity loadOrDefault() {
        return resultService.loadSettingOrDefault();
    }

    /**
     * 행을 잠그고 병합한 값으로 검증한 뒤 저장한다. 첫 저장이 동시에 들어오면 PK(id = 1) 충돌,
     * 잠금 대기 실패·교착은 PessimisticLockingFailureException 으로 나오므로 둘 다 409로 바꾼다.
     */
    @Transactional
    public GetAwardSettingResponse patchSettings(AuthenticatedUser user, PatchAwardSettingRequest request) {
        requireMaster(user);
        LocalDateTime now = LocalDateTime.now(clock);
        try {
            Optional<AwardSettingJpaEntity> existing = settingRepository.findByIdForUpdate(AwardSettingJpaEntity.SINGLETON_ID);
            AwardSettingJpaEntity setting = existing.orElseGet(AwardSettingJpaEntity::defaults);

            // 넣지 않은 쪽은 지금 연도의 기본값으로 채워 저장한다. 비워 두면 해가 바뀔 때 기본값이 다음 해로 넘어간다
            LocalDateTime startAt = request.startAt() != null ? request.startAt() : setting.getEffectiveStartAt(now);
            LocalDateTime endAt = request.endAt() != null ? request.endAt() : setting.getEffectiveEndAt(now);
            if (!startAt.isBefore(endAt)) {
                throw AwardException.invalidVotingPeriod();
            }
            setting.update(
                    request.studentEnabled(), request.teacherEnabled(), request.externalEnabled(), request.worstEnabled(),
                    startAt, endAt,
                    request.popularPublished(), request.worstPublished(), request.showVoteCount(),
                    user.userId(), now);

            if (existing.isPresent()) {
                settingRepository.flush();
            } else {
                setting = settingRepository.saveAndFlush(setting);
            }
            AwardVotingStatus votingStatus = resultService.getVotingStatus(setting);
            for (AwardType type : AwardType.values()) {
                syncWinnerSnapshot(votingStatus, type, now);
                // 투표를 다시 열면 동점이 달라질 수 있어 정해 둔 수상팀을 지운다
                if (!votingStatus.isEnded(type, now)) {
                    tieDecisionService.clear(type);
                }
            }
            return GetAwardSettingResponse.from(setting, now, votingStatus.isOpen(now));
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw AwardException.settingsConflict(e);
        }
    }

    /**
     * 투표가 끝나기 전이나 종료 직후에 공개한 상의 수상팀을 투표가 닫히고 유예가 지나면 확정한다. 이미 확정했으면 아무것도 하지 않는다.
     * 매분 돌므로 잠그지 않고 먼저 거르고, 확정할 상이 있을 때만 설정 행을 잠근다. 공개하지 않은 상의 수상팀은 PATCH 가 지운다.
     */
    @Transactional
    public void finalizePublishedWinners() {
        LocalDateTime now = LocalDateTime.now(clock);
        AwardSettingJpaEntity setting = settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID).orElse(null);
        if (setting == null || !hasWinnerToFinalize(setting, now)) {
            return;
        }
        // 이미 읽은 엔티티는 잠금 조회가 다시 읽지 않아 그 사이 커밋된 PATCH 를 옛 값으로 덮어쓰므로, 잠그면서 다시 읽는다
        entityManager.refresh(setting, LockModeType.PESSIMISTIC_WRITE);
        if (!hasWinnerToFinalize(setting, now)) {
            return;
        }
        AwardVotingStatus votingStatus = resultService.getVotingStatus(setting);
        for (AwardType type : AwardType.values()) {
            if (setting.isPublished(type) && votingStatus.isWinnerFinalizable(type, now)) {
                resultService.snapshotWinnersIfAbsent(setting, type, now);
            }
        }
    }

    /**
     * 성적 공지로 심사 1·2·3등이 바뀔 수 있어, 심사를 반영하는 상의 수상팀을 새 공지 기준으로 다시 확정한다 (#500).
     * 확정하기 전이라도 확정할 수 있으면 여기서 확정해, 동시에 도는 스케줄러가 이전 공지로 확정하지 않게 한다.
     */
    @Transactional
    public void refinalizeJudgingAwards() {
        LocalDateTime now = LocalDateTime.now(clock);
        try {
            AwardSettingJpaEntity setting = settingRepository.findByIdForUpdate(AwardSettingJpaEntity.SINGLETON_ID).orElse(null);
            if (setting == null) {
                return;
            }
            AwardVotingStatus votingStatus = resultService.getVotingStatus(setting);
            for (AwardType type : AwardType.values()) {
                boolean finalizable = setting.isPublished(type) && votingStatus.isWinnerFinalizable(type, now);
                if (type.reflectsJudging() && (setting.isWinnerFinalized(type) || finalizable)) {
                    resultService.clearWinnerSnapshot(setting, type);
                    resultService.snapshotWinnersIfAbsent(setting, type, now);
                }
            }
        } catch (PessimisticLockingFailureException e) {
            throw AwardException.settingsConflict(e);
        }
    }

    // 투표가 끝난 뒤에는 순위 투표·팀 구성 변경으로 공개한 수상팀이 바뀌지 않도록 저장한다 (#449)
    // 투표가 끝나기 전이나 종료 직후 유예 동안 저장하면 중간 순위·늦게 커밋된 표가 빠진 순위가 최종 결과로 굳으므로,
    // 그동안은 저장하지 않고 실시간 순위를 보여 준다. 확정한 수상팀은 공개를 끄거나 투표를 다시 열 때만 지우고, 인기상은 성적 공지를 발행하면 다시 확정한다
    // (종료 시각을 유예 안쪽 과거로 고쳐도 확정한 수상팀은 그대로 두고, 확정하기 전이면 유예 뒤 스케줄러가 확정한다)
    private void syncWinnerSnapshot(AwardVotingStatus votingStatus, AwardType type, LocalDateTime now) {
        AwardSettingJpaEntity setting = votingStatus.setting();
        if (!setting.isPublished(type) || !votingStatus.isEnded(type, now)) {
            resultService.clearWinnerSnapshot(setting, type);
        } else if (votingStatus.isWinnerFinalizable(type, now)) {
            resultService.snapshotWinnersIfAbsent(setting, type, now);
        }
    }

    // 확정할 것이 없을 때는 성적 공지를 읽지 않는다
    private boolean hasWinnerToFinalize(AwardSettingJpaEntity setting, LocalDateTime now) {
        if (!setting.hasUnfinalizedPublishedWinner()) {
            return false;
        }
        AwardVotingStatus votingStatus = resultService.getVotingStatus(setting);
        return Arrays.stream(AwardType.values())
                .anyMatch(type -> setting.isPublished(type) && !setting.isWinnerFinalized(type)
                        && votingStatus.isWinnerFinalizable(type, now));
    }

    private static void requireMaster(AuthenticatedUser user) {
        if (user == null || user.role() != Role.ADMIN || user.adminRole() != AdminRole.MASTER) {
            throw AwardException.settingsForbidden();
        }
    }
}
