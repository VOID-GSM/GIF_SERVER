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
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AwardSettingService {

    private final AwardSettingJpaRepository settingRepository;
    private final AwardResultService resultService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public GetAwardSettingResponse getSettings(AuthenticatedUser user) {
        requireMaster(user);
        return GetAwardSettingResponse.from(loadOrDefault(), LocalDateTime.now(clock));
    }

    /**
     * 설정 행이 없으면 저장하지 않은 기본값(모두 꺼짐)을 돌려준다. 조회는 행을 만들지 않는다.
     */
    @Transactional(readOnly = true)
    public AwardSettingJpaEntity loadOrDefault() {
        return settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(AwardSettingJpaEntity::defaults);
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
            validateMerged(setting, request, startAt, endAt, now);
            boolean popularWasPublished = setting.isPopularPublished();
            boolean worstWasPublished = setting.isWorstPublished();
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
            syncWinnerSnapshot(AwardType.POPULAR, popularWasPublished, setting.isPopularPublished(), now);
            syncWinnerSnapshot(AwardType.WORST, worstWasPublished, setting.isWorstPublished(), now);
            return GetAwardSettingResponse.from(setting, now);
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            throw AwardException.settingsConflict(e);
        }
    }

    // 공개한 수상팀이 공개 뒤 순위 투표·팀 구성 변경으로 바뀌지 않도록 공개하는 순간의 값을 저장한다 (#449)
    private void syncWinnerSnapshot(AwardType type, boolean wasPublished, boolean published, LocalDateTime now) {
        if (!wasPublished && published) {
            resultService.snapshotWinners(type, now);
        } else if (wasPublished && !published) {
            resultService.clearWinnerSnapshot(type);
        }
    }

    private static void validateMerged(AwardSettingJpaEntity current, PatchAwardSettingRequest request,
                                       LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now) {
        if (!startAt.isBefore(endAt)) {
            throw AwardException.invalidVotingPeriod();
        }

        boolean anyPublished = valueOr(request.popularPublished(), current.isPopularPublished())
                || valueOr(request.worstPublished(), current.isWorstPublished());
        if (anyPublished && !now.isAfter(endAt)) {
            throw AwardException.publishWhileVoting();
        }
    }

    private static boolean valueOr(Boolean value, boolean current) {
        return value != null ? value : current;
    }

    private static void requireMaster(AuthenticatedUser user) {
        if (user == null || user.role() != Role.ADMIN || user.adminRole() != AdminRole.MASTER) {
            throw AwardException.settingsForbidden();
        }
    }
}
