package com.example.gifserverv2.domain.award.entity;

/**
 * 동점 규칙 차이를 속성으로 둬서 서비스에 상 종류별 분기를 만들지 않는다(#352, #353에서 WORST 제거 대비).
 */
public enum AwardType {
    POPULAR(true, true),
    WORST(false, false);

    private final boolean tieBreakByJudging;
    private final boolean excludesJudgingWinners;

    AwardType(boolean tieBreakByJudging, boolean excludesJudgingWinners) {
        this.tieBreakByJudging = tieBreakByJudging;
        this.excludesJudgingWinners = excludesJudgingWinners;
    }

    public boolean tieBreakByJudging() {
        return tieBreakByJudging;
    }

    /** 상이 겹치면 상위상만 받도록 심사 1·2·3등 팀을 수상 대상에서 뺀다 */
    public boolean excludesJudgingWinners() {
        return excludesJudgingWinners;
    }
}
