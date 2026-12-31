package com.example.gifserverv2.domain.retrospective.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "retrospective_report", uniqueConstraints = @UniqueConstraint(
        name = "uk_retrospective_report_retrospective_reporter", columnNames = {"retrospective_id", "reporter_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RetrospectiveReportJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "retrospective_id", nullable = false)
    private Long retrospectiveId;

    @Column(name = "reporter_id", nullable = false)
    private Long reporterId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CommentReportReason reason;

    @Column(length = 200)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public RetrospectiveReportJpaEntity(Long retrospectiveId, Long reporterId, CommentReportReason reason, String detail) {
        this.retrospectiveId = retrospectiveId;
        this.reporterId = reporterId;
        this.reason = reason;
        this.detail = detail;
        this.createdAt = Instant.now();
    }
}
