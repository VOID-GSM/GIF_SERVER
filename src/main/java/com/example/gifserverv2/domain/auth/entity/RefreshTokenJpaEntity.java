package com.example.gifserverv2.domain.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 로그인한 기기마다 하나씩 생기는 refresh token. 원문은 쿠키로만 나가고 여기에는 SHA-256 해시만 남긴다. (#389)
 */
@Entity
@Table(name = "refresh_token",
        uniqueConstraints = @UniqueConstraint(name = "uk_refresh_token_token_hash", columnNames = "token_hash"),
        indexes = @Index(name = "idx_refresh_token_user_id", columnList = "user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshTokenJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoke_reason", length = 20)
    private RefreshTokenRevokeReason revokeReason;

    @Column(name = "replaced_by_id")
    private Long replacedById;

    private RefreshTokenJpaEntity(Long userId, String tokenHash, LocalDateTime expiresAt, LocalDateTime createdAt) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public static RefreshTokenJpaEntity issue(Long userId, String tokenHash, LocalDateTime expiresAt, LocalDateTime now) {
        return new RefreshTokenJpaEntity(userId, tokenHash, expiresAt, now);
    }

    public void rotate(LocalDateTime now, Long replacedById) {
        if (revokedAt != null) {
            throw new IllegalStateException("Refresh token already revoked: id=" + id);
        }
        this.revokedAt = now;
        this.revokeReason = RefreshTokenRevokeReason.ROTATED;
        this.replacedById = replacedById;
    }

    public void revoke(LocalDateTime now, RefreshTokenRevokeReason reason) {
        if (revokedAt != null) {
            return;
        }
        this.revokedAt = now;
        this.revokeReason = reason;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isActive(LocalDateTime now) {
        return !isRevoked() && !isExpired(now);
    }
}
