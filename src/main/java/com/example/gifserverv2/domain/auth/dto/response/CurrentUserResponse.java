package com.example.gifserverv2.domain.auth.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "내 정보")
public record CurrentUserResponse(
        @Schema(description = "사용자 ID", example = "12")
        Long id,
        @Schema(description = "이메일", example = "s24001@gsm.hs.kr")
        String email,
        @Schema(description = "이름", example = "홍길동")
        String name,
        @Schema(description = "학번. 학생이 아니면 null", example = "2101")
        String studentNumber,
        @Schema(description = "학년. 학생이 아니면 null", example = "2")
        String grade,
        @Schema(description = "권한. USER / ADMIN / EXTERNAL", example = "USER")
        String role,
        @Schema(description = "계정 유형. STUDENT / TEACHER / EXTERNAL", example = "STUDENT")
        String accountType,
        @Schema(description = "선생님 역할. 선생님이 아니면 null")
        String adminRole,
        @Schema(description = "선생님 담당 팀. 없으면 null")
        String adminTeam,
        @Schema(description = "학년부장 여부", example = "false")
        boolean isGradeHead,
        @Schema(description = "학생회 여부. 학생(USER)이 아니면 항상 false", example = "false")
        boolean studentCouncil,
        @Schema(description = "학생 팀 내 역할 LEADER / MEMBER. 없으면 null", example = "LEADER")
        String clientRole,
        @Schema(description = "소속 프로젝트 ID (팀장인 프로젝트 우선). 없으면 null", example = "1")
        Long projectId,
        @Schema(description = "소속 팀 이름. 없으면 null", example = "VOID")
        String clientTeam,
        @Schema(description = "연동된 GitHub 아이디. 없으면 null", example = "octocat")
        String githubUsername,
        @Schema(description = "GitHub 아바타 URL. 없으면 null")
        String githubAvatarUrl,
        @Schema(description = "코인 잔액", example = "120")
        int coinBalance,
        @Schema(description = "외부 사용자가 이름·휴대전화번호를 입력했는지. 학생·선생님·Google 관리자는 항상 true. false면 `POST /api/auth/external/profile`로 입력받는다", example = "true")
        boolean profileCompleted,
        @Schema(description = "재학생이 약관에 동의했는지. 선생님·외부 사용자는 항상 true. false면 약관 화면을 보여주고 `POST /api/auth/terms`로 동의를 기록한다", example = "true")
        boolean termsAgreed,
        @Schema(description = "새로 발급된 토큰. 내 정보 수정 응답에서만 채워지고 그 외에는 null")
        String accessToken
) {
}