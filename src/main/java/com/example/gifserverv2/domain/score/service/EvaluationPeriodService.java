package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.score.dto.response.GetEvaluationPeriodResponse;
import com.example.gifserverv2.domain.score.entity.EvaluationPeriod;
import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import com.example.gifserverv2.domain.score.exception.ScoreException;
import com.example.gifserverv2.domain.score.repository.EvaluationPeriodRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EvaluationPeriodService {

    private final EvaluationPeriodRepository periodRepository;

    @Transactional(readOnly = true)
    public void validateEvaluationPeriod(ScoreCategory category) {
        LocalDateTime now = LocalDateTime.now();
        EvaluationPeriod period = periodRepository.findById(category)
                .orElseGet(() -> getDefaultPeriod(category));

        if (!period.isWithinPeriod(now)) {
            throw ScoreException.outOfEvaluationPeriod(category);
        }
    }

    @Transactional(readOnly = true)
    public List<GetEvaluationPeriodResponse> getPeriods() {
        LocalDateTime now = LocalDateTime.now();
        Map<ScoreCategory, EvaluationPeriod> saved = periodRepository.findAll().stream()
                .collect(Collectors.toMap(EvaluationPeriod::getCategory, Function.identity()));

        return Arrays.stream(ScoreCategory.values())
                .map(category -> {
                    EvaluationPeriod period = saved.get(category);
                    return period != null
                            ? GetEvaluationPeriodResponse.of(period, false, now)
                            : GetEvaluationPeriodResponse.of(getDefaultPeriod(category), true, now);
                })
                .toList();
    }

    @Transactional
    public void updateStartDate(AuthenticatedUser user, ScoreCategory category, LocalDateTime startDate) {
        if (user.adminRole() != AdminRole.MASTER) {
            throw new IllegalArgumentException("평가 기간 설정 권한은 Master 교사에게만 있습니다.");
        }

        int currentYear = LocalDateTime.now().getYear();
        LocalDateTime fixedEndDate = getFixedEndDate(currentYear);

        validateStartDate(startDate, fixedEndDate);

        EvaluationPeriod period = periodRepository.findById(category)
                .orElse(new EvaluationPeriod(category, startDate, fixedEndDate));

        period.updatePeriod(startDate, fixedEndDate);
        periodRepository.save(period);
    }

    private void validateStartDate(LocalDateTime startDate, LocalDateTime endDate) {
        if (startDate == null) {
            throw new IllegalArgumentException("평가 시작일은 필수 항목입니다.");
        }
        if (startDate.isAfter(endDate) || startDate.isEqual(endDate)) {
            throw new IllegalArgumentException("평가 시작일은 마감일(12월 29일)보다 이전이어야 합니다.");
        }
    }

    private EvaluationPeriod getDefaultPeriod(ScoreCategory category) {
        int currentYear = LocalDateTime.now().getYear();
        LocalDateTime defaultEndDate = getFixedEndDate(currentYear);
        // 순위 투표는 행사 전에 미리 할 수 있도록 12월 1일부터 연다 (#385)
        LocalDateTime defaultStartDate = category == ScoreCategory.VOTE
                ? LocalDateTime.of(currentYear, 12, 1, 0, 0, 0)
                : LocalDateTime.of(currentYear, 12, 28, 0, 0, 0);

        return new EvaluationPeriod(category, defaultStartDate, defaultEndDate);
    }

    private LocalDateTime getFixedEndDate(int year) {
        return LocalDateTime.of(year, 12, 29, 23, 59, 59);
    }
}