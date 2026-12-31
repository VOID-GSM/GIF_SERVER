package com.example.gifserverv2.domain.engagement.dto.response;

import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "좋아요를 누른 사람")
public record GetLikeUserResponse(
        @Schema(description = "사용자 ID. `GET /api/users/{userId}`에 그대로 쓴다", example = "34")
        Long userId,
        @Schema(description = "이름. 사용자를 찾을 수 없으면 null", example = "홍길동")
        String name,
        @Schema(description = "프로필 이미지 URL(업로드 이미지, 없으면 GitHub 아바타). 없으면 null", example = "https://avatars.githubusercontent.com/u/1")
        String profileImage,
        @Schema(description = "계정 종류. STUDENT / TEACHER / EXTERNAL. 선생님은 프로필 조회가 404라 링크를 걸지 않는다. 사용자를 찾을 수 없으면 null", example = "STUDENT")
        AccountType accountType,
        @Schema(description = "좋아요를 누른 시각 (UTC, ISO-8601)", example = "2026-12-31T01:23:45Z")
        Instant likedAt
) {
    public static GetLikeUserResponse of(Long userId, UserEntity user, Instant likedAt) {
        if (user == null) {
            return new GetLikeUserResponse(userId, null, null, null, likedAt);
        }
        return new GetLikeUserResponse(userId, user.getName(), user.getDisplayProfileImageUrl(), AccountType.of(user), likedAt);
    }
}
