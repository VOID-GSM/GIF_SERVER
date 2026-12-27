package com.example.gifserverv2.domain.project.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectAiSummaryTest {

    @Test
    void 새_요약을_저장하면_지금_규칙_버전이_기록된다() {
        Project project = Project.builder().name("택배왔숑").teamName("VOID").build();
        assertThat(project.getAiSummaryVersion()).isZero();

        project.updateAiSummary("택배 도착을 실시간으로 알려주는 알림 서비스");

        assertThat(project.getAiSummaryVersion()).isEqualTo(Project.AI_SUMMARY_VERSION);
    }
}
