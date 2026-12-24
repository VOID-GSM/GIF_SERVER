package com.example.gifserverv2.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** 인증번호 로그인으로 만든 계정의 합성 이메일. 실제로 발급될 수 없는 .local 도메인을 쓴다. */
public final class TeacherCodeEmail {

    private static final String PREFIX = "teacher-code-";
    private static final String DOMAIN = "@teacher.gif.local";
    private static final int HASH_LENGTH = 32;

    private TeacherCodeEmail() {
    }

    public static String of(String normalizedName) {
        return PREFIX + sha256Hex(normalizedName).substring(0, HASH_LENGTH) + DOMAIN;
    }

    public static boolean isSynthetic(String email) {
        return email != null && email.endsWith(DOMAIN);
    }

    static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256Hex(String value) {
        return HexFormat.of().formatHex(sha256(value));
    }
}
