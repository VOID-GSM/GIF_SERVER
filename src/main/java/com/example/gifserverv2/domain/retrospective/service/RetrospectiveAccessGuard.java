package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** 댓글·좋아요를 남기거나 볼 수 있는 기록인지 확인한다. 활동 기록 상세와 같은 기준이다. */
@Component
@RequiredArgsConstructor
public class RetrospectiveAccessGuard {

    private final RetrospectiveRepository retrospectiveRepository;

    public void requireReadable(Long userId, Long retrospectiveId) {
        validate(userId, retrospectiveRepository.findById(retrospectiveId));
    }

    /** 같은 사용자의 연타와 기록 삭제가 겹치지 않게 기록 행을 잠근다. 트랜잭션의 첫 조회여야 앞선 요청의 결과를 읽는다. */
    public void lockReadable(Long userId, Long retrospectiveId) {
        validate(userId, retrospectiveRepository.findByIdForUpdate(retrospectiveId));
    }

    private static void validate(Long userId, Optional<Retrospective> found) {
        Retrospective retrospective = found
                .filter(r -> !r.isDraft() && !r.isHidden())
                .orElseThrow(RetrospectiveException::notFound);
        if (!retrospective.isPublicPost() && !retrospective.isOwnedBy(userId)) {
            throw RetrospectiveException.accessDenied();
        }
    }
}
