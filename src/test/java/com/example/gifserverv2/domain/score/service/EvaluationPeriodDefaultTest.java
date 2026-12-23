package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.score.dto.response.GetEvaluationPeriodResponse;
import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(EvaluationPeriodService.class)
class EvaluationPeriodDefaultTest {

    @Autowired EvaluationPeriodService service;

    @Test
    void 설정하지_않은_순위_투표는_12월_1일부터_열리고_다른_영역은_12월_28일부터다() {
        int year = LocalDateTime.now().getYear();
        Map<ScoreCategory, GetEvaluationPeriodResponse> periods = service.getPeriods().stream()
                .collect(Collectors.toMap(GetEvaluationPeriodResponse::category, Function.identity()));

        assertThat(periods.get(ScoreCategory.VOTE).startDate()).isEqualTo(LocalDateTime.of(year, 12, 1, 0, 0, 0));
        assertThat(periods.get(ScoreCategory.VOTE).endDate()).isEqualTo(LocalDateTime.of(year, 12, 29, 23, 59, 59));
        assertThat(periods.get(ScoreCategory.VOTE).isDefault()).isTrue();
        assertThat(periods.get(ScoreCategory.MAJOR).startDate()).isEqualTo(LocalDateTime.of(year, 12, 28, 0, 0, 0));
    }
}
