package com.example.gifserverv2.domain.user.entity;

public enum AdminRole {
    MAJOR_TEACHER,
    GENERAL_TEACHER,
    MASTER,
    VOID;

    /** 심사가 선생님 순위 투표로 바뀌어 교과 구분을 받지 않으므로, 역할이 없는 선생님 계정에 이 값을 준다. */
    public static final AdminRole DEFAULT_TEACHER = GENERAL_TEACHER;

    public boolean isSubjectTeacher() {
        return this == MAJOR_TEACHER || this == GENERAL_TEACHER;
    }

    public static boolean isSubjectTeacher(AdminRole adminRole) {
        return adminRole != null && adminRole.isSubjectTeacher();
    }

    public boolean isAdmin() {
        return this == MAJOR_TEACHER || this == GENERAL_TEACHER || this == MASTER || this == VOID;
    }
}
