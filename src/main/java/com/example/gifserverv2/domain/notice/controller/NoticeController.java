package com.example.gifserverv2.domain.notice.controller;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.DetailNoticeResponse;
import com.example.gifserverv2.domain.notice.dto.response.GetNoticeTeacherResponse;
import com.example.gifserverv2.domain.notice.dto.response.ListNoticeResponse;
import com.example.gifserverv2.domain.notice.service.NoticeService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
@Tag(name = "공지사항", description = "선생님 또는 학생회가 공지를 작성하면 디스코드 채널로도 전달된다. 조회는 학생·선생님 모두 가능하다. 선생님 전용 공지는 선생님과 학생회만 조회할 수 있다.")
@RestController
@RequestMapping("/api/notice")
@RequiredArgsConstructor
public class NoticeController {

    private final NoticeService noticeService;

    @Operation(summary = "공지 작성 (선생님·학생회)", description = "공지를 저장하고 디스코드로 알린다. 학생회는 선생님과 같은 범위로 작성한다. 학생회가 선생님을 태그하면 알림 문구는 '학생회 OOO 학생이 …'이다. `targetGrades`, `targetProjectIds`는 표시용 대상 정보이며 조회 범위를 제한하지 않는다. `taggedTeacherIds`(선택, 최대 20명)로 선생님을 태그하면 커밋 후 해당 선생님에게 알림 내역과 Web Push를 보내고, 디스코드 임베드에 태그된 선생님을 표시한다. 생략하거나 빈 배열이면 태그하지 않는다. `tagAllTeachers`가 true면 본인·VOID 운영 계정을 뺀 선생님 전원에게 알리고 디스코드에 '선생님 전체'로 표시하며, `taggedTeacherIds`와 함께 지정하면 400이다. `teacherOnly`가 true면 학생회가 아닌 학생의 목록·상세에서 보이지 않고 디스코드로 보내지 않으며, `targetGrades`·`targetProjectIds`와 함께 지정하면 400이다. 받는 선생님은 선생님 태그로 정하고, 태그가 없으면 알림 없이 선생님 화면에만 보인다. 본인·중복·없는 사용자·선생님이 아닌 ID는 400이며 이때 공지는 저장되지 않는다. 응답 본문은 공지 ID(숫자)다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "작성 성공. 공지 ID 반환"),
            @ApiResponse(responseCode = "400", description = "제목·내용 누락 또는 길이 초과, 태그 대상 오류(20명 초과·빈 값·중복·본인·없는 사용자·선생님 아님·전체 태그와 개별 태그 동시 지정), 선생님 전용 공지에 대상 학년·팀 지정"),
            @ApiResponse(responseCode = "403", description = "선생님 또는 학생회가 아님")
    })
    @PostMapping
    @PreAuthorize("hasRole('ADMIN') or (hasRole('USER') and principal.studentCouncil())")
    public ResponseEntity<Long> createNotice(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateNoticeRequest request
    ) {
        return ResponseEntity.ok(noticeService.createNotice(user, request));
    }

    @Operation(summary = "공지 목록", description = "공지를 최신순으로 반환한다. 학생회가 아닌 학생에게는 선생님 전용(`teacherOnly`) 공지를 빼고 반환한다. 선생님과 학생회는 모두 받는다. 각 항목의 `taggedTeachers`는 태그된 선생님(`userId`, `name`)을 이름순으로 담으며, 태그가 없거나 `taggedAllTeachers`가 true면 빈 배열이다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공")
    })
    @GetMapping
    public ResponseEntity<List<ListNoticeResponse>> getAllNotices(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(noticeService.getAllNotices(user));
    }

    @Operation(summary = "태그할 선생님 목록 (선생님·학생회)", description = "공지 작성 시 태그할 수 있는 선생님(본인·VOID 운영 계정 제외)의 ID와 이름을 이름순으로 반환한다. 모든 선생님(ADMIN)과 학생회가 호출할 수 있다. 선생님이 없으면 빈 배열이다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "403", description = "선생님 또는 학생회가 아님")
    })
    @GetMapping("/teachers")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('USER') and principal.studentCouncil())")
    public ResponseEntity<List<GetNoticeTeacherResponse>> getTaggableTeachers(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(noticeService.getTaggableTeachers(user.userId()));
    }

    @Operation(summary = "공지 상세", description = "공지 하나를 반환한다. 학생회가 아닌 학생이 선생님 전용 공지를 조회하면 없는 공지와 같이 404다. `taggedTeachers`는 태그된 선생님(`userId`, `name`)을 이름순으로 담으며, 태그가 없거나 `taggedAllTeachers`가 true면 빈 배열이다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "공지 없음 또는 학생회가 아닌 학생이 선생님 전용 공지를 조회")
    })
    @GetMapping("/{noticeId}")
    public ResponseEntity<DetailNoticeResponse> getNotice(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "공지 ID", example = "5") @PathVariable Long noticeId
    ) {
        return ResponseEntity.ok(noticeService.getNotice(noticeId, user));
    }

    @Operation(summary = "공지 삭제 (선생님)")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님"),
            @ApiResponse(responseCode = "404", description = "공지 없음")
    })
    @DeleteMapping("/{noticeId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteNotice(@Parameter(description = "공지 ID", example = "5") @PathVariable Long noticeId) {
        noticeService.deleteNotice(noticeId);
        return ResponseEntity.noContent().build();
    }
}
