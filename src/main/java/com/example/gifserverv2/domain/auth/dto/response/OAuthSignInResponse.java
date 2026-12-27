package com.example.gifserverv2.domain.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "로그인 응답")
public record OAuthSignInResponse(
        @Schema(description = "API 호출에 사용할 JWT. Authorization: Bearer 헤더로 보낸다", example = "eyJhbGciOiJIUzI1NiJ9...")
        String accessToken,
        @Schema(description = "accessToken 유효 시간(초). 프론트 인증 쿠키 maxAge에 쓴다", example = "3600")
        long accessTokenExpiresIn,
        @Schema(description = "사용자 ID", example = "1")
        Long userId,
        @Schema(description = "이메일", example = "s24001@gsm.hs.kr")
        String email,
        @Schema(description = "이름", example = "홍길동")
        String name,
        @Schema(description = "학번. 학생이 아니면 null", example = "2101")
        String studentNumber,
        @Schema(description = "학년. 학생이 아니면 null", example = "2")
        String grade,
        @Schema(description = "권한. USER(학생) / ADMIN(선생님) / EXTERNAL(외부 사용자)", example = "USER")
        String role,
        @Schema(description = "계정 유형. STUDENT / TEACHER / EXTERNAL", example = "STUDENT")
        String accountType,
        @Schema(description = "선생님 역할. MASTER / MAJOR_TEACHER / GENERAL_TEACHER / VOID. 선생님이 아니면 null. 역할이 없던 선생님은 로그인할 때 GENERAL_TEACHER를 받는다", example = "MAJOR_TEACHER")
        String adminRole,
        @Schema(description = "선생님 담당 팀. 없으면 null")
        String adminTeam,
        @Schema(description = "학년부장 여부", example = "false")
        boolean gradeHead,
        @Schema(description = "학생회 여부. 학생(USER)이 아니면 항상 false", example = "false")
        boolean studentCouncil,
        @Schema(description = "학생 팀 내 역할. LEADER / MEMBER. 학생이 아니거나 정하지 않았으면 null", example = "LEADER")
        String clientRole,
        @Schema(description = "외부 사용자가 이름·휴대전화번호를 입력했는지. 학생·선생님·Google 관리자는 항상 true. false면 `POST /api/auth/external/profile`로 입력받는다", example = "true")
        boolean profileCompleted,
        @Schema(description = "재학생이 약관에 동의했는지. 선생님·외부 사용자는 항상 true. false면 약관 화면을 보여주고 `POST /api/auth/terms`로 동의를 기록한다", example = "true")
        boolean termsAgreed,
        @Schema(description = "로그인 시작 시 넘긴 복귀 경로. 없거나 허용되지 않은 경로면 null", example = "/project/1")
        String returnTo) {

    /**
     * 로그인 시작 시 받은 복귀 경로를 담은 응답을 만든다.
     */
    public OAuthSignInResponse withReturnTo(String returnTo) {
        return new OAuthSignInResponse(accessToken, accessTokenExpiresIn, userId, email, name, studentNumber, grade, role,
                accountType, adminRole, adminTeam, gradeHead, studentCouncil, clientRole, profileCompleted, termsAgreed, returnTo);
    }
}
