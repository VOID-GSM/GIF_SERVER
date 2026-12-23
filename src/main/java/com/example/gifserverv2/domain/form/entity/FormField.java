package com.example.gifserverv2.domain.form.entity;

import com.example.gifserverv2.global.file.AllowedFileExtensions;
import jakarta.persistence.*;
import lombok.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "form_field")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class FormField {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "form_id", nullable = false)
    private Form form;

    @Column(nullable = false, length = 50)
    private String title;

    @Column(length = 200)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FieldType type;

    @Column(nullable = false)
    private int orderIndex;

    @Column(length = 200)
    private String allowedExtensions;

    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean required;

    public enum FieldType {
        TEXT,
        FILE,
        CALENDAR
    }

    public List<String> getAllowedExtensionList() {
        if (allowedExtensions == null || allowedExtensions.isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(allowedExtensions.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isBlank())
                .toList();
    }

    public void update(String title, String description, FieldType type, int orderIndex,
                        String allowedExtensions, boolean required) {
        this.title = title;
        this.description = description;
        this.type = type;
        this.orderIndex = orderIndex;
        this.allowedExtensions = allowedExtensions;
        this.required = required;
    }

    public boolean isExtensionAllowed(String extension) {
        if (extension == null || extension.isBlank()) {
            return false;
        }
        String normalized = extension.trim().toLowerCase();
        if (normalized.startsWith(".")) {
            normalized = normalized.substring(1);
        }
        // "url"은 외부 링크 제출 허용 표시일 뿐 파일 확장자가 아니다.
        // 링크만 체크한 항목은 확장자 제한이 없는 것으로 본다(클라이언트와 동일한 해석).
        List<String> allowed = getAllowedExtensionList().stream()
                .filter(ext -> !AllowedFileExtensions.LINK.equals(ext))
                .toList();
        return allowed.isEmpty() || allowed.contains(normalized);
    }
}