package com.example.gifserverv2.domain.notice.dto.response;

import com.example.gifserverv2.domain.notice.entity.Notice;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "공지 상세")
public record DetailNoticeResponse(
        @Schema(description = "공지 ID", example = "5")
        Long id,
        @Schema(description = "제목", example = "중간 발표 일정 안내")
        String title,
        @Schema(description = "내용", example = "11월 20일 오후 2시에 진행합니다.")
        String content,
        @Schema(description = "대상 학년", example = "[1, 2]")
        List<Integer> targetGrades,
        @Schema(description = "대상 팀 이름 (삭제된 프로젝트는 제외)", example = "[\"VOID\"]")
        List<String> targetTeamNames,
        @Schema(description = "태그된 선생님 (이름 가나다순). 태그가 없거나 사용자 행이 사라진 경우 그 항목은 빠지며, null이 아니라 빈 배열이다")
        List<GetNoticeTeacherResponse> taggedTeachers,
        @Schema(description = "선생님 전체 태그 여부. true면 taggedTeachers는 빈 배열이며 '선생님 전체'로 표시한다", example = "false")
        boolean taggedAllTeachers,
        @Schema(description = "선생님 전용 공지 여부. 학생회가 아닌 학생에게는 true인 공지가 내려가지 않는다", example = "false")
        boolean teacherOnly,
        @Schema(description = "첨부 이미지 URL (올린 순서). 없으면 null이 아니라 빈 배열", example = "[\"https://api.gif.io.kr/files/notice/3f2a9c1e-7b4d-4e2a-9f10-2c8d5e6a7b90.png\"]")
        List<String> imageUrls,
        @Schema(description = "작성 일시", example = "2026-11-09T10:00:00")
        LocalDateTime createdAt
) {
    public static DetailNoticeResponse from(Notice notice, List<String> targetTeamNames,
                                            List<GetNoticeTeacherResponse> taggedTeachers) {
        return new DetailNoticeResponse(
                notice.getId(),
                notice.getTitle(),
                notice.getContent(),
                notice.getTargetGrades(),
                targetTeamNames,
                taggedTeachers,
                notice.isTaggedAllTeachers(),
                notice.isTeacherOnly(),
                List.copyOf(notice.getImageUrls()),
                notice.getCreatedAt()
        );
    }
}