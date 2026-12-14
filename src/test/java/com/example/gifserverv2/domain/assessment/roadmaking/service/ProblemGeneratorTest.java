package com.example.gifserverv2.domain.assessment.roadmaking.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemGeneratorTest {

    ProblemGenerator generator = new ProblemGenerator();

    @Test
    void 최고_난도는_쉬운_단계로_내려가지_않고_최소_울타리_4개_이상인_문제를_낸다() {
        for (int i = 0; i < 200; i++) {
            ProblemGenerator.GeneratedProblem problem = generator.generate(8);

            assertThat(problem.minFenceCount()).isGreaterThanOrEqualTo(4);
            assertThat(problem.board().vehicles()).hasSize(4);
        }
    }
}
