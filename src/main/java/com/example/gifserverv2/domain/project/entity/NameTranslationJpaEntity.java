package com.example.gifserverv2.domain.project.entity;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

/**
 * 프로젝트명·팀명·사람 이름의 일본어 표기 캐시. (#281)
 * MySQL 기본 콜레이션은 대소문자를 구분하지 않아 (kind, source) 대신 원문 해시를 unique 키로 쓴다.
 */
@Entity
@Table(name = "name_translation",
        uniqueConstraints = @UniqueConstraint(name = "uk_name_translation_source_hash", columnNames = "source_hash"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NameTranslationJpaEntity {

    public static final int MAX_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // MySQL 에서 EnumType.STRING 은 기본으로 enum(...) 컬럼이 되어 enum 값을 추가하면 저장이 실패한다. VARCHAR 로 고정한다.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private NameTranslationKind kind;

    @Column(nullable = false, length = MAX_LENGTH)
    private String source;

    @Column(name = "source_hash", nullable = false, length = 64)
    private String sourceHash;

    @Column(name = "translated_ja", nullable = false, length = MAX_LENGTH)
    private String translatedJa;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public NameTranslationJpaEntity(NameTranslationKind kind, String source, String translatedJa, Instant createdAt) {
        this.kind = kind;
        this.source = source;
        this.sourceHash = sourceHash(kind, source);
        this.translatedJa = translatedJa;
        this.createdAt = createdAt;
    }

    public boolean matches(NameTranslationKind kind, String source) {
        return this.kind == kind && this.source.equals(source);
    }

    // 한글이 없는 이름은 그대로 쓰므로 번역하지 않는다. 컬럼보다 긴 이름은 저장할 수 없어 번역하지 않는다.
    public static boolean isTranslatable(String source) {
        return source != null && source.length() <= MAX_LENGTH && containsHangul(source);
    }

    public static boolean containsHangul(String text) {
        return text != null && text.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HANGUL);
    }

    public static String sourceHash(NameTranslationKind kind, String source) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((kind.name() + ":" + source).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
