package com.example.gifserverv2.domain.retrospective.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "retrospective_comment", indexes = {
        @Index(name = "idx_retrospective_comment_retrospective", columnList = "retrospective_id"),
        @Index(name = "idx_retrospective_comment_user", columnList = "user_id, created_at")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RetrospectiveCommentJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "retrospective_id", nullable = false)
    private Long retrospectiveId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 작성 시점의 작성자 이름 */
    @Column(name = "author_name", nullable = false, length = 50)
    private String authorName;

    @Column(nullable = false, length = 500)
    private String content;

    /** VOID 권한 계정이 숨긴 댓글 여부 */
    @Column(nullable = false)
    private boolean hidden;

    /** 삭제된 시각. null 이면 삭제되지 않은 댓글 */
    @Column(name = "deleted_at")
    private Instant deletedAt;


    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public RetrospectiveCommentJpaEntity(Long retrospectiveId, Long userId, String authorName, String content) {
        this.retrospectiveId = retrospectiveId;
        this.userId = userId;
        this.authorName = authorName;
        this.content = content;
        this.createdAt = Instant.now();
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId.equals(userId);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isVisible() {
        return !hidden && !isDeleted();
    }

    public void hide() {
        this.hidden = true;
    }

    public void unhide() {
        this.hidden = false;
    }

    public void softDelete() {
        this.deletedAt = Instant.now();
    }
}
