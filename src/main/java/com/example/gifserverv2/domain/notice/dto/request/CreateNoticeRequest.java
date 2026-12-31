package com.example.gifserverv2.domain.notice.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "공지 작성 요청")
public record CreateNoticeRequest(
        @Schema(description = "제목 (최대 100자)", example = "중간 발표 일정 안내")
        @NotBlank(message = "제목은 필수 입력 항목입니다.")
        @Size(max = 100, message = "제목은 100자를 초과할 수 없습니다.")
        String title,

        @Schema(description = "내용 (최대 2000자)", example = "11월 20일 오후 2시에 진행합니다.")
        @NotBlank(message = "내용은 필수 입력 항목입니다.")
        @Size(max = 2000, message = "내용은 2000자를 초과할 수 없습니다.")
        String content,

        @Schema(description = "대상 학년 (선택, 표시용)", example = "[1, 2]")
        List<Integer> targetGrades,
        @Schema(description = "대상 프로젝트 ID (선택, 표시용)", example = "[1, 4]")
        List<Long> targetProjectIds,

        @Schema(description = "태그할 선생님 사용자 ID (선택, 최대 20명). 태그된 선생님에게 알림을 보낸다. 생략·null·빈 배열이면 태그 없음. 본인·중복·선생님이 아닌 ID는 400", example = "[3, 7]")
        @Size(max = 20, message = "선생님은 최대 20명까지 태그할 수 있습니다.")
        List<@NotNull(message = "태그할 선생님 ID에 빈 값이 있습니다.") Long> taggedTeacherIds,

        @Schema(description = "선생님 전체 태그 (선택). true면 본인·VOID 운영 계정을 뺀 선생님 전원에게 알림을 보낸다. taggedTeacherIds와 함께 지정하면 400", example = "false")
        Boolean tagAllTeachers,

        @Schema(description = "선생님 전용 공지 (선택). true면 학생에게 보이지 않고 디스코드로 보내지 않는다. targetGrades·targetProjectIds와 함께 지정하면 400", example = "false")
        Boolean teacherOnly,

        @Schema(description = "첨부 이미지 URL (선택, 최대 10개). POST /api/notice/image 응답의 url을 보여줄 순서대로 넣는다. 생략·null·빈 배열이면 이미지 없음. 이 서버에 업로드한 이미지가 아니거나 중복이면 400",
                example = "[\"https://api.gif.io.kr/files/notice/3f2a...-....png\"]")
        @Size(max = 10, message = "이미지는 최대 10개까지 첨부할 수 있습니다.")
        List<@NotBlank(message = "이미지 URL에 빈 값이 있습니다.")
             @Size(max = 500, message = "이미지 URL은 500자를 초과할 수 없습니다.") String> imageUrls
) {}