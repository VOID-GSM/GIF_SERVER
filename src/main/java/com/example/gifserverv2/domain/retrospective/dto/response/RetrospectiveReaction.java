package com.example.gifserverv2.domain.retrospective.dto.response;


/** 활동 기록의 좋아요 수, 내 좋아요 여부, 댓글 수(숨김·삭제 제외) */
public record RetrospectiveReaction(long likeCount, boolean liked, long commentCount) {

    public static RetrospectiveReaction empty() {
        return new RetrospectiveReaction(0, false, 0);
    }
}
