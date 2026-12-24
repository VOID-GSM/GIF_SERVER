package com.example.gifserverv2.global.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;

public final class ConstraintViolations {

    private ConstraintViolations() {
    }

    public static boolean isUniqueViolation(Throwable e) {
        ConstraintViolationException violation = find(e);
        return violation != null && violation.getKind() == ConstraintKind.UNIQUE;
    }

    /** Hibernate 가 DB 메시지에서 뽑은 제약 이름. 찾지 못하면 null */
    public static String constraintName(Throwable e) {
        ConstraintViolationException violation = find(e);
        return violation == null ? null : violation.getConstraintName();
    }

    private static ConstraintViolationException find(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation;
            }
            if (cause.getCause() == cause) {
                return null;
            }
        }
        return null;
    }
}
