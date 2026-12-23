package com.example.gifserverv2.domain.award.entity;

/**
 * 동점 규칙 차이를 속성으로 둬서 서비스에 상 종류별 분기를 만들지 않는다(#352, #353에서 WORST 제거 대비).
 */
public enum AwardType {
    POPULAR(true),
    WORST(false);

    private final boolean tieBreakByJudging;

    AwardType(boolean tieBreakByJudging) {
        this.tieBreakByJudging = tieBreakByJudging;
    }

    public boolean tieBreakByJudging() {
        return tieBreakByJudging;
    }
}
