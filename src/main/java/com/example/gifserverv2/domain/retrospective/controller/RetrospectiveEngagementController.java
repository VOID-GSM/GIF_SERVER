package com.example.gifserverv2.domain.retrospective.controller;

import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserPageResponse;
import com.example.gifserverv2.domain.engagement.dto.response.LikeResponse;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateCommentReportRequest;
import com.example.gifserverv2.domain.retrospective.dto.request.CreateRetrospectiveCommentRequest;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetRetrospectiveCommentResponse;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveCommentService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveLikeService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveLikeUserService;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "활동 기록 댓글·좋아요", description = """
        활동 기록(회고록)의 댓글, 좋아요, 댓글 좋아요, 댓글 신고. 학생·선생님이 호출할 수 있고 외부 사용자는 호출할 수 없다.
        전체 공개 기록과 내 기록에만 쓸 수 있다. 임시 저장 기록은 404다.""")
@RestController
@RequestMapping("/api/retrospective/{retrospectiveId}")
@RequiredArgsConstructor
public class RetrospectiveEngagementController {

    private final RetrospectiveLikeService likeService;
    private final RetrospectiveCommentService commentService;
    private final RetrospectiveLikeUserService likeUserService;

    @Operation(summary = "활동 기록 좋아요 토글", description = "누르지 않았으면 추가하고, 이미 눌렀으면 취소한다. 내 기록에도 누를 수 있다. 처리 후 상태와 좋아요 수를 반환한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "처리 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 다른 사람의 비공개 기록"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록")
    })
    @PostMapping("/like")
    public ResponseEntity<LikeResponse> toggleLike(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId
    ) {
        return ResponseEntity.ok(likeService.toggleLike(user.userId(), retrospectiveId));
    }

    @Operation(summary = "활동 기록 좋아요한 사람 목록 (작성자)", description = """
            기록 작성자만 호출할 수 있다. 최근에 누른 순이다.
            `page`는 1부터(1보다 작으면 1), `size`는 1~50(기본 20, 범위를 벗어나면 가까운 값으로 보정).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "작성자가 아님, 외부 사용자"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록")
    })
    @GetMapping("/likes")
    public ResponseEntity<GetLikeUserPageResponse> getLikeUsers(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "페이지 번호 (1부터)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50)", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(likeUserService.getLikeUsers(user.userId(), retrospectiveId, page, size));
    }

    @Operation(summary = "댓글 좋아요한 사람 목록 (댓글 작성자)", description = """
            댓글 작성자만 호출할 수 있다. 최근에 누른 순이다.
            `page`는 1부터(1보다 작으면 1), `size`는 1~50(기본 20, 범위를 벗어나면 가까운 값으로 보정).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "댓글 작성자가 아님, 외부 사용자"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록, 댓글이 없거나 숨김·삭제됨")
    })
    @GetMapping("/comments/{commentId}/likes")
    public ResponseEntity<GetLikeUserPageResponse> getCommentLikeUsers(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId,
            @Parameter(description = "페이지 번호 (1부터)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50)", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(likeUserService.getCommentLikeUsers(user.userId(), retrospectiveId, commentId, page, size));
    }

    @Operation(summary = "활동 기록 댓글 목록", description = """
            최신순이며 숨김·삭제된 댓글은 제외한다. 첫 요청은 `lastId` 없이 보내고, 이후에는 직전 응답의 `nextCursor`를 `lastId`로 보낸다.
            `nextCursor`가 null이면 끝이다. 사이에 댓글이 등록·삭제돼도 중복이나 누락이 없다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 다른 사람의 비공개 기록"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록")
    })
    @GetMapping("/comments")
    public ResponseEntity<GetRetrospectiveCommentPageResponse> getComments(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "직전 응답의 `nextCursor`. 없으면 최신 댓글부터", example = "31") @RequestParam(required = false) Long lastId,
            @Parameter(description = "가져올 개수 (1~50, 기본 20). 범위를 벗어나면 가까운 값으로 보정", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(commentService.getComments(user.userId(), retrospectiveId, lastId, size));
    }

    @Operation(summary = "활동 기록 댓글 작성", description = "같은 사용자는 활동 기록 댓글을 1분에 5개까지 작성할 수 있다. 작성된 댓글을 201로 반환한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "작성 성공"),
            @ApiResponse(responseCode = "400", description = "내용이 비었거나 500자 초과"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않았거나 사용자를 찾을 수 없음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 다른 사람의 비공개 기록"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록"),
            @ApiResponse(responseCode = "429", description = "1분 내 작성 횟수(5회) 초과")
    })
    @PostMapping("/comments")
    public ResponseEntity<GetRetrospectiveCommentResponse> createComment(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Valid @RequestBody CreateRetrospectiveCommentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commentService.createComment(user.userId(), retrospectiveId, request));
    }

    @Operation(summary = "활동 기록 댓글 삭제", description = "본인 댓글만 삭제할 수 있다. 선생님(`role=ADMIN`)은 모든 댓글을 삭제할 수 있다. 기록이 비공개로 바뀐 뒤에도 자기 댓글은 삭제할 수 있다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 본인 댓글이 아님"),
            @ApiResponse(responseCode = "404", description = "댓글이 없거나 이미 삭제됨, 다른 기록의 댓글")
    })
    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId
    ) {
        commentService.deleteComment(user.userId(), user.role() == Role.ADMIN, retrospectiveId, commentId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "댓글 좋아요 토글", description = "누르지 않았으면 추가하고, 이미 눌렀으면 취소한다. 내 댓글에도 누를 수 있다. 처리 후 상태와 댓글 좋아요 수를 반환한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "처리 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 다른 사람의 비공개 기록"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록, 댓글이 없거나 숨김·삭제됨, 다른 기록의 댓글")
    })
    @PostMapping("/comments/{commentId}/like")
    public ResponseEntity<LikeResponse> toggleCommentLike(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId
    ) {
        return ResponseEntity.ok(likeService.toggleCommentLike(user.userId(), retrospectiveId, commentId));
    }

    @Operation(summary = "댓글 신고", description = "같은 댓글은 한 번만 신고할 수 있고 취소할 수 없다. 신고해도 댓글이 바로 숨겨지지는 않으며, VOID 권한 계정이 확인해 숨기거나 삭제한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "신고 접수"),
            @ApiResponse(responseCode = "400", description = "사유 누락 또는 잘못된 사유, 자세한 내용 200자 초과, 본인 댓글"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 다른 사람의 비공개 기록"),
            @ApiResponse(responseCode = "404", description = "기록이 없거나 임시 저장 기록, 댓글이 없거나 숨김·삭제됨, 다른 기록의 댓글"),
            @ApiResponse(responseCode = "409", description = "이미 신고한 댓글")
    })
    @PostMapping("/comments/{commentId}/report")
    public ResponseEntity<Void> reportComment(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "활동 기록 ID", example = "15") @PathVariable Long retrospectiveId,
            @Parameter(description = "댓글 ID", example = "10") @PathVariable Long commentId,
            @Valid @RequestBody CreateCommentReportRequest request
    ) {
        commentService.reportComment(user.userId(), retrospectiveId, commentId, request);
        return ResponseEntity.noContent().build();
    }
}
