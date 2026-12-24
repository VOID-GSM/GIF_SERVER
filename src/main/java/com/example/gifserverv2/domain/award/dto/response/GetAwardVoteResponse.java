package com.example.gifserverv2.domain.award.dto.response;

import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Schema(description = "내 인기상·워스트상 투표 현황과 지금 열린 상·기간")
public record GetAwardVoteResponse(
        @Schema(description = "상 종류 → 학년 → 고른 프로젝트 ID. 모든 상 종류가 키로 들어가고(안 고른 상은 빈 객체), 안 고른 학년 키는 없다. 설정이 꺼져도 저장된 표는 그대로 보인다",
                example = "{\"POPULAR\":{\"1\":12,\"2\":34},\"WORST\":{}}")
        Map<AwardType, Map<Integer, Long>> votes,
        @Schema(description = "지금 투표할 수 있는 상 종류", example = "[\"POPULAR\"]")
        List<AwardType> enabledTypes,
        @Schema(description = "실제로 적용되는 투표 시작 시각(KST). 설정을 저장한 적 없으면 그해 12월 28일 00:00", example = "2026-12-28T00:00:00")
        LocalDateTime startAt,
        @Schema(description = "실제로 적용되는 투표 종료 시각(KST, 포함). 설정을 저장한 적 없으면 그해 12월 29일 23:59:59", example = "2026-12-29T23:59:59")
        LocalDateTime endAt,
        @Schema(description = "지금 투표 기간인지", example = "true")
        @JsonProperty("isOpen")
        boolean isOpen,
        @Schema(description = "호출자 계정 유형", example = "STUDENT")
        AccountType accountType,
        @Schema(description = "호출자 계정 유형의 투표가 허용됐는지. 개발팀(VOID) 계정과 adminRole이 없는 관리자는 항상 false", example = "true")
        boolean voterEnabled
) {

    public static GetAwardVoteResponse of(Map<AwardType, Map<Integer, Long>> votes, List<AwardType> enabledTypes,
                                          AwardSettingJpaEntity setting, LocalDateTime now,
                                          AccountType accountType, boolean voterEnabled) {
        return new GetAwardVoteResponse(votes, enabledTypes, setting.getEffectiveStartAt(now), setting.getEffectiveEndAt(now),
                setting.isVotingOpen(now), accountType, voterEnabled);
    }
}
