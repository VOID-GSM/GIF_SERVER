package com.example.gifserverv2.domain.retrospective.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "retrospective_post")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Retrospective {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(length = 100)
    private String title;

    @Column(length = 400)
    private String summary;

    @Lob
    @Column(length = 20000)
    private String content;

    @Column(name = "thumbnail_url", length = 500)
    private String thumbnailUrl;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private RetrospectiveCategory category;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private RetrospectiveVisibility visibility;

    @Column(name = "is_draft", nullable = false)
    private boolean isDraft;

    @Column(nullable = false)
    @Builder.Default
    private boolean hidden = false;

    @Column(name = "bookmark_count", nullable = false)
    @Builder.Default
    private long bookmarkCount = 0L;

    @ElementCollection
    @CollectionTable(name = "retrospective_related_work", joinColumns = @JoinColumn(name = "retrospective_id"))
    @BatchSize(size = 100)
    @Builder.Default
    private List<RetrospectiveRelatedWork> relatedWorks = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "retrospective_tag", joinColumns = @JoinColumn(name = "retrospective_id"))
    @Column(name = "tag", length = 30)
    @BatchSize(size = 100)
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    @Column(name = "like_count", nullable = false)
    @Builder.Default
    private long likeCount = 0L;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public void applyPatch(
            String title,
            String content,
            RetrospectiveCategory category,
            RetrospectiveVisibility visibility,
            List<RetrospectiveRelatedWork> relatedWorks,
            String summary,
            List<String> tags
    ) {
        if (title != null) this.title = title;
        if (content != null) this.content = content;
        if (category != null) this.category = category;
        if (visibility != null) this.visibility = visibility;
        if (relatedWorks != null) {
            this.relatedWorks.clear();
            this.relatedWorks.addAll(relatedWorks);
        }
        if (summary != null) this.summary = summary;
        if (tags != null) {
            this.tags.clear();
            this.tags.addAll(tags);
        }
        this.updatedAt = LocalDateTime.now();
    }

    public void changeThumbnailUrl(String thumbnailUrl) {
        this.thumbnailUrl = thumbnailUrl;
    }

    public void hide() {
        this.hidden = true;
    }

    public void unhide() {
        this.hidden = false;
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId.equals(userId);
    }

    public boolean isPublicPost() {
        return this.visibility == RetrospectiveVisibility.PUBLIC;
    }

    public void increaseBookmarkCount() {
        this.bookmarkCount++;
    }

    public void decreaseBookmarkCount() {
        if (this.bookmarkCount > 0) {
            this.bookmarkCount--;
        }
    }

    public void increaseLikeCount() {
        this.likeCount++;
    }

    public void decreaseLikeCount() {
        if (this.likeCount > 0) {
            this.likeCount--;
        }
    }
}