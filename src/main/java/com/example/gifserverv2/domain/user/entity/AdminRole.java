package com.example.gifserverv2.domain.user.entity;

public enum AdminRole {
    MAJOR_TEACHER,
    GENERAL_TEACHER,
    MASTER,
    VOID;

    /** 심사가 선생님 순위 투표로 바뀌어 교과 구분을 받지 않으므로, 역할이 없는 선생님 계정에 이 값을 준다. */
    public static final AdminRole DEFAULT_TEACHER = GENERAL_TEACHER;

    private static final String REQUIRED_SUBJECT_TEACHER_MESSAGE = "선생님 교과 역할을 선택해야 합니다.";
    private static final String INVALID_SUBJECT_TEACHER_MESSAGE = "선생님은 전공 교과 또는 일반 교과 중 하나를 선택해야 합니다.";

    public boolean isSubjectTeacher() {
        return this == MAJOR_TEACHER || this == GENERAL_TEACHER;
    }

    public static boolean isSubjectTeacher(AdminRole adminRole) {
        return adminRole != null && adminRole.isSubjectTeacher();
    }

    public static String subjectTeacherValidationMessage(AdminRole adminRole) {
        if (adminRole == null) {
            return REQUIRED_SUBJECT_TEACHER_MESSAGE;
        }

        if (adminRole == MASTER || adminRole == VOID) {
            return null;
        }

        return adminRole.isSubjectTeacher() ? null : INVALID_SUBJECT_TEACHER_MESSAGE;
    }

    /** 공통 인증번호로 연결된 계정은 전공·일반 교과 외의 역할을 새로 고를 수 없다. */
    public static boolean isRestrictedForTeacherCode(AdminRole requested, AdminRole current, boolean teacherCodeLinked) {
        return teacherCodeLinked && requested != null && !requested.isSubjectTeacher() && requested != current;
    }

    public static String selfAssignmentMessage(AdminRole requested, AdminRole current) {
        if (requested == VOID && current != VOID) {
            return "VOID 권한은 직접 지정할 수 없습니다.";
        }
        return null;
    }

    public boolean isAdmin() {
        return this == MAJOR_TEACHER || this == GENERAL_TEACHER || this == MASTER || this == VOID;
    }
}
