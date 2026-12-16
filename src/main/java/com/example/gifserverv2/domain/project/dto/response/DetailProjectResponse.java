package com.example.gifserverv2.domain.project.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

@Schema(description = "프로젝트 상세 (학생·선생님용)")
public record DetailProjectResponse(
        @Schema(description = "프로젝트 ID", example = "1")
        Long id,
        @Schema(description = "프로젝트 이름. `lang=ja`이고 일본어 표기가 있으면 일본어(한글 부분만 가타카나), 없으면 원문", example = "GIF")
        String name,
        @Schema(description = "팀 이름. `lang=ja`이고 일본어 표기가 있으면 일본어(한글 부분만 가타카나), 없으면 원문", example = "VOID")
        String teamName,
        @Schema(description = "프로젝트 설명. `lang=ja`이고 일본어 번역이 있으면 일본어, 없으면 한국어 원문", example = "아이디어 페스티벌 운영 플랫폼")
        String description,
        @Schema(description = "description 이 AI 번역문인지. 한국어 원문이면 false", example = "false")
        boolean descriptionTranslated,
        @Schema(description = "로고 이미지 URL. 없으면 null", example = "/files/project-logos/abc.png")
        String logo,
        @Schema(description = "학년", example = "2")
        Integer grade,
        @Schema(description = "팀원 목록. 팀장(LEADER)이 맨 앞, 나머지는 학번 오름차순, 학번이 없거나 사용자를 찾을 수 없는 팀원은 맨 뒤. 순위가 같으면 userId 오름차순")
        List<MemberInfo> members,
        @Schema(description = "좋아요 수", example = "12")
        long likeCount,
        @Schema(description = "내가 좋아요를 눌렀는지. 비로그인이면 false", example = "false")
        @JsonProperty("isLiked") boolean isLiked,
        @Schema(description = "조회수", example = "340")
        long viewCount,
        @Schema(description = "댓글 수 (숨김·삭제 제외)", example = "5")
        long commentCount
) implements ProjectDetailResponse {
    @Schema(description = "팀원 정보")
    public record MemberInfo(
            @Schema(description = "사용자 ID", example = "12")
            Long userId,
            @Schema(description = "이름. `lang=ja`이고 일본어 표기가 있으면 가타카나(예: イ・ハギョン), 없으면 원문. 사용자를 찾을 수 없으면 null", example = "홍길동", nullable = true)
            String name,
            @Schema(description = "학번", example = "2101")
            String studentNumber,
            @Schema(description = "팀 내 역할. LEADER / MEMBER", example = "LEADER")
            String role,
            @Schema(description = "계정 유형. STUDENT / TEACHER / EXTERNAL. TEACHER는 프로필 조회가 404라 링크를 비활성화한다. 사용자를 찾을 수 없으면 null", example = "STUDENT", nullable = true)
            AccountType accountType
    ) {}

    public static DetailProjectResponse from(Project project, LocalizedText description, LocalizedNames names,
                                             Map<Long, UserEntity> userMap,
                                             long likeCount, boolean isLiked,
                                             long viewCount, long commentCount) {
        List<MemberInfo> memberInfos = ProjectMemberOrder.sort(project.getMembers(), userMap).stream()
                .map(m -> {
                    UserEntity user = userMap.get(m.getUserId());
                    String name = names.memberName(user);
                    String studentNumber = user != null ? user.getStudentNumber() : null;
                    AccountType accountType = user != null ? AccountType.of(user) : null;
                    return new MemberInfo(m.getUserId(), name, studentNumber, m.getRole().name(), accountType);
                })
                .toList();

        return new DetailProjectResponse(
                project.getId(), names.name(), names.teamName(),
                description.text(), description.translated(), project.getLogo(), project.getGrade(),
                memberInfos, likeCount, isLiked, viewCount, commentCount
        );
    }
}