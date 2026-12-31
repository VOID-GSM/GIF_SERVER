package com.example.gifserverv2.domain.retrospective.entity;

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

@Entity
@Table(name = "retrospective_like", uniqueConstraints = @UniqueConstraint(
        name = "uk_retrospective_like_retrospective_user", columnNames = {"retrospective_id", "user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RetrospectiveLikeJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "retrospective_id", nullable = false)
    private Long retrospectiveId;

    @Column(name = "user_id", nullable = false)
    private Long userId;


    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public RetrospectiveLikeJpaEntity(Long retrospectiveId, Long userId) {
        this.retrospectiveId = retrospectiveId;
        this.userId = userId;
        this.createdAt = Instant.now();
    }
}
