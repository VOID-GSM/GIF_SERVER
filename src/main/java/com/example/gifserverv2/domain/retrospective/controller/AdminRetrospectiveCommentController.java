package com.example.gifserverv2.domain.retrospective.controller;

import com.example.gifserverv2.domain.retrospective.dto.response.GetReportedCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.service.AdminRetrospectiveCommentService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "활동 기록 댓글 신고 관리 (VOID)", description = "신고된 활동 기록 댓글을 확인하고 숨김·삭제한다. 이 태그의 API는 VOID 권한 계정(`adminRole=VOID`)만 호출할 수 있고, 다른 선생님은 403이다.")
@RestController
@RequestMapping("/api/admin/retrospective-comments")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminRetrospectiveCommentController {

    private final AdminRetrospectiveCommentService commentService;

    @Operation(summary = "신고된 댓글 목록 (VOID)", description = "최근에 신고된 댓글부터 반환한다. 숨긴 댓글은 포함하고 삭제된 댓글은 제외한다. 비공개로 바뀐 기록의 댓글도 나온다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "VOID 권한 계정이 아님")
    })
    @GetMapping("/reported")
    public ResponseEntity<GetReportedCommentPageResponse> getReportedComments(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "페이지 번호 (1부터). 1보다 작으면 1로 처리", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50, 기본 20). 범위를 벗어나면 가까운 값으로 보정", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(commentService.getReportedComments(user, page, size));
    }

    @Operation(summary = "댓글 숨김 (VOID)", description = "숨긴 댓글은 댓글 목록과 댓글 수에서 빠진다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "숨김 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "VOID 권한 계정이 아님"),
            @ApiResponse(responseCode = "404", description = "댓글이 없거나 삭제됨")
    })
    @PatchMapping("/{commentId}/hide")
    public ResponseEntity<Void> hide(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId
    ) {
        commentService.hide(user, commentId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "댓글 숨김 해제 (VOID)", description = "숨긴 댓글을 다시 보이게 한다. 신고 내역은 남는다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "해제 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "VOID 권한 계정이 아님"),
            @ApiResponse(responseCode = "404", description = "댓글이 없거나 삭제됨")
    })
    @PatchMapping("/{commentId}/unhide")
    public ResponseEntity<Void> unhide(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId
    ) {
        commentService.unhide(user, commentId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "댓글 삭제 (VOID)", description = "삭제하면 신고된 댓글 목록에서도 빠지고 되돌릴 수 없다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "VOID 권한 계정이 아님"),
            @ApiResponse(responseCode = "404", description = "댓글이 없거나 삭제됨")
    })
    @DeleteMapping("/{commentId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId
    ) {
        commentService.delete(user, commentId);
        return ResponseEntity.noContent().build();
    }
}
