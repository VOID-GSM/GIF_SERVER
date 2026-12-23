package com.example.gifserverv2.global.file;

import java.util.Set;

public final class AllowedFileExtensions {

    // svg 는 같은 오리진의 /files/** 에서 열면 안에 든 스크립트가 실행되므로 받지 않는다 (#371)
    public static final Set<String> ALL = Set.of(
            "pdf", "ppt", "pptx", "doc", "docx", "hwp", "hwpx", "xls", "xlsx", "txt", "zip",
            "png", "jpg", "jpeg", "gif", "webp", "bmp",
            "mp4", "mov", "avi", "mkv",
            "mp3", "wav"
    );

    public static final String LINK = "url";

    public static boolean isSupported(String extension) {
        return ALL.contains(extension) || LINK.equals(extension);
    }

    private AllowedFileExtensions() {
    }
}