package com.example.gifserverv2.domain.retrospective.controller;

import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyLikedRetrospectivePageResponse;
import com.example.gifserverv2.domain.retrospective.dto.response.GetMyRetrospectiveCommentPageResponse;
import com.example.gifserverv2.domain.retrospective.service.MyRetrospectiveService;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "마이페이지")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class MyRetrospectiveController {

    private final MyRetrospectiveService myRetrospectiveService;
    private final RetrospectiveService retrospectiveService;

    @Operation(summary = "내가 활동 기록에 쓴 댓글 목록", description = """
            내가 활동 기록(회고록)에 쓴 댓글을 최신순(작성 시각 → ID 역순)으로 준다. 학생·선생님이 호출할 수 있고 외부 사용자는 호출할 수 없다.
            삭제한 댓글은 제외한다. 관리자가 숨긴 댓글은 `hidden: true`로 포함한다(활동 기록 댓글 목록에는 보이지 않는다).
            댓글을 볼 수 없는 기록(임시 저장 기록, 숨긴 기록, 다른 사람의 비공개 기록)에 단 댓글은 제외한다. 숨긴 기록은 작성자 본인의 기록이어도 제외한다(댓글 목록이 404라서).
            `page`는 1부터(1보다 작으면 1), `size`는 1~50(기본 20, 범위를 벗어나면 가까운 값으로 보정).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자")
    })
    @GetMapping("/retrospective-comments")
    public ResponseEntity<GetMyRetrospectiveCommentPageResponse> getMyComments(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "페이지 번호 (1부터)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50)", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(myRetrospectiveService.getMyComments(user.userId(), page, size));
    }

    @Operation(summary = "내가 좋아요한 활동 기록 댓글 목록", description = """
            내가 좋아요를 누른 활동 기록(회고록) 댓글을 좋아요 누른 최신순(누른 시각 → ID 역순)으로 준다. 학생·선생님이 호출할 수 있고 외부 사용자는 호출할 수 없다.
            삭제되거나 관리자가 숨긴 댓글은 제외한다. 댓글을 볼 수 없는 기록(임시 저장 기록, 숨긴 기록, 다른 사람의 비공개 기록)의 댓글도 제외한다. 숨긴 기록은 작성자 본인의 기록이어도 제외한다.
            `page`는 1부터(1보다 작으면 1), `size`는 1~50(기본 20, 범위를 벗어나면 가까운 값으로 보정).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자")
    })
    @GetMapping("/retrospective-comment-likes")
    public ResponseEntity<GetMyLikedRetrospectiveCommentPageResponse> getMyLikedComments(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "페이지 번호 (1부터)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50)", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(myRetrospectiveService.getMyLikedComments(user.userId(), page, size));
    }

    @Operation(summary = "내가 좋아요한 활동 기록 목록", description = """
            내가 좋아요를 누른 활동 기록(회고록)을 좋아요 누른 최신순(누른 시각 → ID 역순)으로 준다. 학생·선생님이 호출할 수 있고 외부 사용자는 호출할 수 없다.
            항목은 활동 기록 목록(`GET /api/retrospective`)의 항목과 같은 필드에 `likedAt`(좋아요 누른 시각, UTC ISO-8601)이 더해진다.
            임시 저장 기록과 지금 볼 수 없는 기록(다른 사람의 비공개 기록·숨긴 기록)은 제외한다.
            `page`는 1부터(1보다 작으면 1), `size`는 1~50(기본 20, 범위를 벗어나면 가까운 값으로 보정).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자")
    })
    @GetMapping("/retrospective-likes")
    public ResponseEntity<GetMyLikedRetrospectivePageResponse> getMyLikedRetrospectives(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "페이지 번호 (1부터)", example = "1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "페이지 크기 (1~50)", example = "20") @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(retrospectiveService.getMyLikedList(user.userId(), page, size));
    }
}
