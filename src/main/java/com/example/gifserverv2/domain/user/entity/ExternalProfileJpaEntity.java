package com.example.gifserverv2.domain.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 외부 사용자가 처음 가입할 때 입력한 이름·휴대전화번호. 다중 계정 투표를 막는 용도이고 수집 기간이 끝나면 파기한다. (#351)
 * 파기 후에도 행은 남겨 "입력했음"과 동의 기록을 유지한다.
 */
@Entity
@Table(name = "external_profile",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_external_profile_user", columnNames = "user_id"),
                @UniqueConstraint(name = "uk_external_profile_phone_hash", columnNames = "phone_hash")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExternalProfileJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "name", length = 50)
    private String name;

    /** Base64(IV + 암호문 + GCM 태그) */
    @Column(name = "phone_encrypted", length = 255)
    private String phoneEncrypted;

    /** 정규화한 번호의 HMAC-SHA256 hex. 암호문은 매번 달라 중복 판정은 이 값으로 한다 */
    @Column(name = "phone_hash", length = 64)
    private String phoneHash;

    @Column(name = "over14_confirmed", nullable = false)
    private boolean over14Confirmed;

    @Column(name = "terms_agreed_at", nullable = false)
    private Instant termsAgreedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "purged_at")
    private Instant purgedAt;

    private ExternalProfileJpaEntity(Long userId, String name, String phoneEncrypted, String phoneHash, Instant now) {
        this.userId = userId;
        this.name = name;
        this.phoneEncrypted = phoneEncrypted;
        this.phoneHash = phoneHash;
        this.over14Confirmed = true;
        this.termsAgreedAt = now;
        this.createdAt = now;
    }

    public static ExternalProfileJpaEntity create(Long userId, String name, String phoneEncrypted, String phoneHash,
                                                  Instant now) {
        return new ExternalProfileJpaEntity(userId, name, phoneEncrypted, phoneHash, now);
    }

    public void purge(Instant now) {
        if (isPurged()) {
            return;
        }
        this.name = null;
        this.phoneEncrypted = null;
        this.phoneHash = null;
        this.purgedAt = now;
    }

    public boolean isPurged() {
        return purgedAt != null;
    }
}
