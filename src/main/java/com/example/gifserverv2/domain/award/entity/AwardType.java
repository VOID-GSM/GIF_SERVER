package com.example.gifserverv2.domain.award.entity;

/**
 * 심사 반영 여부 차이를 속성으로 둬서 서비스에 상 종류별 분기를 만들지 않는다(#352, #353에서 WORST 제거 대비).
 */
public enum AwardType {
    POPULAR(true),
    WORST(false);

    private final boolean reflectsJudging;

    AwardType(boolean reflectsJudging) {
        this.reflectsJudging = reflectsJudging;
    }

    /** 득표 동점을 선생님 심사 결과로 가르고, 상이 겹치면 상위상만 받도록 심사 1·2·3등 팀을 수상 대상에서 뺀다 */
    public boolean reflectsJudging() {
        return reflectsJudging;
    }
}
