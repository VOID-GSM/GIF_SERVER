package com.example.gifserverv2.domain.score.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "학년별 순위 투표 현황")
public record GetTeacherRankVoterListResponse(
        @Schema(description = "학년 (1 또는 2)", example = "1")
        int grade,
        @Schema(description = "teachers 중 투표한 선생님 수", example = "5")
        int votedCount,
        @Schema(description = "teachers 전체 수", example = "12")
        int totalCount,
        @Schema(description = "투표 대상 선생님 목록. 투표한 선생님 먼저, 그 안에서 이름 → ID 순. 대상이 없으면 빈 배열")
        List<GetTeacherRankVoterResponse> teachers
) {

    public static GetTeacherRankVoterListResponse from(int grade, List<GetTeacherRankVoterResponse> teachers) {
        int votedCount = (int) teachers.stream().filter(GetTeacherRankVoterResponse::voted).count();
        return new GetTeacherRankVoterListResponse(grade, votedCount, teachers.size(), teachers);
    }
}
