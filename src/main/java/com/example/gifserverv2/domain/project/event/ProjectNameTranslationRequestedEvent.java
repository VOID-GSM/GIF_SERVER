package com.example.gifserverv2.domain.project.event;

import com.example.gifserverv2.domain.project.entity.NameTranslationKind;

import java.util.List;

// 일본어 조회에서 일본어 표기가 아직 없는 이름이 있을 때 발행한다. names 에는 표기가 없는 이름만 담는다.
public record ProjectNameTranslationRequestedEvent(Long projectId, List<Name> names) {

    public ProjectNameTranslationRequestedEvent {
        names = List.copyOf(names);
    }

    public record Name(NameTranslationKind kind, String source) {}
}
