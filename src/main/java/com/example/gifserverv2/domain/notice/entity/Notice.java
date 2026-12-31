package com.example.gifserverv2.domain.notice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "notice")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Notice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(nullable = false)
    private Long createdByUserId;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @ElementCollection
    @CollectionTable(name = "notice_target_grade", joinColumns = @JoinColumn(name = "notice_id"))
    @Column(name = "grade")
    @BatchSize(size = 100)
    @Builder.Default
    private List<Integer> targetGrades = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "notice_target_project", joinColumns = @JoinColumn(name = "notice_id"))
    @Column(name = "project_id")
    @BatchSize(size = 100)
    @Builder.Default
    private List<Long> targetProjectIds = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "notice_tagged_teacher", joinColumns = @JoinColumn(name = "notice_id"))
    @Column(name = "teacher_id", nullable = false)
    @BatchSize(size = 100)
    @Builder.Default
    private Set<Long> taggedTeacherIds = new LinkedHashSet<>();

    @ElementCollection
    @CollectionTable(name = "notice_image", joinColumns = @JoinColumn(name = "notice_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "image_url", nullable = false, length = 500)
    @BatchSize(size = 100)
    @Builder.Default
    private List<String> imageUrls = new ArrayList<>();

    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean taggedAllTeachers = false;

    @Column(nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean teacherOnly = false;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}