package com.example.gifserverv2.domain.form.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Entity
@Table(name = "form_submit", uniqueConstraints = @UniqueConstraint(
        name = "uk_form_submit_form_project", columnNames = {"form_id", "project_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class FormSubmit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "form_id", nullable = false)
    private Form form;

    @Column(nullable = false)
    private Long projectId;

    @Column(nullable = false)
    private Long submittedByUserId;

    @Column(nullable = false)
    private LocalDateTime submittedAt;

    @Column
    private LocalDateTime lastModifiedAt;

    @Column(length = 1000)
    private String aiSummary;

    @Column
    private LocalDateTime aiSummarizedAt;

    @OneToMany(mappedBy = "formSubmit", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<FormFieldAnswer> answers = new ArrayList<>();

    @PrePersist
    public void prePersist() {
        this.submittedAt = LocalDateTime.now();
        this.lastModifiedAt = this.submittedAt;
    }

    public List<FormFieldAnswer> getAnswersOfCurrentFields() {
        Set<Long> fieldIds = form.getFields().stream()
                .map(FormField::getId)
                .collect(Collectors.toSet());
        return answers.stream()
                .filter(answer -> fieldIds.contains(answer.getFormField().getId()))
                .toList();
    }

    public void updateAiSummary(String aiSummary) {
        this.aiSummary = aiSummary;
        this.aiSummarizedAt = LocalDateTime.now();
    }

    public void clearAiSummary() {
        this.aiSummary = null;
        this.aiSummarizedAt = null;
    }

    public void updateSubmitter(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("userId must not be null");
        }
        this.submittedByUserId = userId;
        // 마감 준수는 최초 제출 시각으로 판단하므로 submittedAt 은 바꾸지 않는다 (#497)
        this.lastModifiedAt = LocalDateTime.now();
    }

    @Column
    private Boolean deadlineCompliedOverride;

    public void overrideDeadlineComplied(Boolean deadlineComplied) {
        this.deadlineCompliedOverride = deadlineComplied;
    }

    public boolean isDeadlineComplied() {
        if (this.deadlineCompliedOverride != null) {
            return this.deadlineCompliedOverride;
        }
        return !this.submittedAt.isAfter(this.form.getDeadline());
    }
}