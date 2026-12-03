package com.example.gifserverv2.domain.notice.dto.response;

import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "선생님 요약 (공지 태그용)")
public record GetNoticeTeacherResponse(
        @Schema(description = "선생님 사용자 ID", example = "3")
        Long userId,
        @Schema(description = "선생님 이름", example = "김선생")
        String name
) {
    public static GetNoticeTeacherResponse from(UserEntity user) {
        return new GetNoticeTeacherResponse(user.getId(), user.getName());
    }
}
