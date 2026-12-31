package com.example.gifserverv2.domain.award.dto.response;

import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "인기상·워스트상 투표 설정. 한 번도 저장하지 않았으면 모두 false, 투표 기간은 기본 기간")
public record GetAwardSettingResponse(
        @Schema(description = "학생 투표 허용", example = "true")
        boolean studentEnabled,
        @Schema(description = "선생님 투표 허용", example = "true")
        boolean teacherEnabled,
        @Schema(description = "외부 사용자 투표 허용", example = "false")
        boolean externalEnabled,
        @Schema(description = "워스트상 투표 사용", example = "false")
        boolean worstEnabled,
        @Schema(description = "실제로 적용되는 투표 시작 시각(KST). 설정을 저장한 적 없으면 그해 12월 28일 10:00", example = "2026-12-28T10:00:00")
        LocalDateTime startAt,
        @Schema(description = "실제로 적용되는 투표 종료 시각(KST, 포함). 설정을 저장한 적 없으면 그해 12월 29일 23:59:59", example = "2026-12-29T23:59:59")
        LocalDateTime endAt,
        @Schema(description = "인기상 결과 공개", example = "false")
        boolean popularPublished,
        @Schema(description = "워스트상 결과 공개", example = "false")
        boolean worstPublished,
        @Schema(description = "공개 결과에 득표수·득표율 표시", example = "false")
        boolean showVoteCount,
        @Schema(description = "지금 투표할 수 있는 상이 하나라도 있는지. 투표 기간이어도 인기상 결과가 공지됐고 워스트상이 꺼져 있으면 false", example = "false")
        @JsonProperty("isOpen")
        boolean isOpen,
        @Schema(description = "마지막 저장 시각. 한 번도 저장하지 않았으면 null", example = "2026-12-22T10:00:00", nullable = true)
        LocalDateTime updatedAt
) {

    public static GetAwardSettingResponse from(AwardSettingJpaEntity setting, LocalDateTime now, boolean isOpen) {
        return new GetAwardSettingResponse(
                setting.isStudentEnabled(),
                setting.isTeacherEnabled(),
                setting.isExternalEnabled(),
                setting.isWorstEnabled(),
                setting.getEffectiveStartAt(now),
                setting.getEffectiveEndAt(now),
                setting.isPopularPublished(),
                setting.isWorstPublished(),
                setting.isShowVoteCount(),
                isOpen,
                setting.getUpdatedAt());
    }
}
