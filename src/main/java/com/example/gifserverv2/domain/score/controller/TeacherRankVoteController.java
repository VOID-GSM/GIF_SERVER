package com.example.gifserverv2.domain.score.controller;

import com.example.gifserverv2.domain.score.dto.request.CreateTeacherRankVoteRequest;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoteResponse;
import com.example.gifserverv2.domain.score.dto.response.GetTeacherRankVoterListResponse;
import com.example.gifserverv2.domain.score.dto.response.GetVoteResultResponse;
import com.example.gifserverv2.domain.score.service.TeacherRankVoteService;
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

@Tag(name = "순위 투표", description = """
        선생님이 학년마다 1·2·3등 팀을 하나씩(서로 다른 팀) 고른다. 1등 5점·2등 3점·3등 1점을 합산한다.
        순위는 총점 → 1등 표 수 → 2등 표 수 순으로 비교하고, 셋이 모두 같으면 공동 순위(같은 rank, isTied=true)로 내려주며 최종 결정은 전문교육부가 한다.
        공동 순위 다음 순위는 건너뛴다(예: 1, 1, 3). 기간은 `GET /api/score/period`의 VOTE.
        학년 소속은 팀원 학번 첫 자리로 판정한다(프로젝트 목록의 학년 필터와 같은 기준).""")
@RestController
@RequestMapping("/api/score/vote")
@RequiredArgsConstructor
public class TeacherRankVoteController {

    private final TeacherRankVoteService teacherRankVoteService;

    @Operation(summary = "내 순위 투표 조회 (선생님)", description = """
            로그인한 선생님이 해당 학년에 고른 1·2·3등 프로젝트 ID를 반환한다. 고르지 않은 칸은 null이고, 한 번도 투표하지 않았으면 셋 다 null이다(404 아님).
            저장한 뒤 그 팀이 학년에서 빠졌어도 저장된 값을 그대로 보여준다. 투표 기간과 무관하게 조회할 수 있다.
            선생님(`adminRole` = MAJOR_TEACHER·GENERAL_TEACHER·MASTER)만 호출할 수 있다. VOID 계정과 `adminRole`이 없는 관리자는 403.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "grade 누락, 숫자가 아님, 1·2가 아님"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), VOID 계정, adminRole 없음")
    })
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GetTeacherRankVoteResponse> getMyVote(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(teacherRankVoteService.getMyVote(user, grade));
    }

    @Operation(summary = "순위 투표 저장 (선생님)", description = """
            해당 학년의 내 1·2·3등 투표를 보낸 값으로 통째로 바꾼다. 1등 5점·2등 3점·3등 1점.
            - null인 칸은 고르지 않은 것으로 저장한다. 셋 다 null이면 그 학년의 내 투표를 모두 지운다.
            - null이 아닌 칸끼리 같은 팀을 고를 수 없다.
            - 고른 팀은 모두 존재하고 그 학년에 속해야 한다.
            - 다른 학년의 내 투표는 바뀌지 않는다. 같은 본문을 다시 보내도 결과가 같다(멱등).
            투표 기간(`GET /api/score/period`의 VOTE. 기본 12월 1일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.
            선생님(`adminRole` = MAJOR_TEACHER·GENERAL_TEACHER·MASTER)만 호출할 수 있다. VOID 계정과 `adminRole`이 없는 관리자는 403.
            검사 순서: 본문 형식(grade 1·2) → 권한 → 기간 → 중복 → 존재 → 학년 소속. 그래서 권한이 없어도 본문이 잘못되면 400이다. 응답은 저장 직후 값이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공. 저장 직후 1·2·3등(안 고른 칸은 null)"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류, grade 누락·1·2가 아님, 투표 기간이 아님, 같은 팀 중복 선택, 해당 학년의 프로젝트가 아님"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), VOID 계정, adminRole 없음"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트"),
            @ApiResponse(responseCode = "409", description = "같은 선생님의 동시 저장 충돌. 다시 시도")
    })
    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GetTeacherRankVoteResponse> saveMyVote(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateTeacherRankVoteRequest request) {
        return ResponseEntity.ok(teacherRankVoteService.saveMyVote(user, request));
    }

    @Operation(summary = "학년별 순위 투표 결과 (선생님)", description = """
            해당 학년에 속한 모든 프로젝트의 득표를 순위 순으로 반환한다. 표가 없는 팀도 0점으로 포함된다(둘 이상이면 공동 꼴찌).
            - 득표 총점 = 1등 표 × 5 + 2등 표 × 3 + 3등 표 × 1
            - 순위: 총점 → 1등 표 수 → 2등 표 수 순으로 비교한다. 셋이 모두 같으면 같은 rank에 `isTied=true`이고 최종 결정은 전문교육부가 한다. 다음 순위는 건너뛴다(1, 1, 3).
            - 같은 순위끼리는 프로젝트 ID 오름차순으로 나열한다.
            - 학년에서 빠진 팀에 들어간 표는 세지 않는다. 프로젝트가 없으면 빈 배열.
            투표 기간 중에도 실시간으로 조회할 수 있다. 아이디어 페스티벌 담당(`adminRole=MASTER`) 선생님만 호출할 수 있다. 다른 선생님·VOID·역할이 없는 관리자는 403.
            검사 순서는 권한 → 학년이라 MASTER가 아닌 관리자는 학년이 잘못돼도 403이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공. 프로젝트가 없으면 빈 배열"),
            @ApiResponse(responseCode = "400", description = "grade 누락, 숫자가 아님, 1·2가 아님"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(다른 선생님·VOID·역할 없음)")
    })
    @GetMapping("/result")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<GetVoteResultResponse>> getResult(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(teacherRankVoteService.getResult(user, grade));
    }

    @Operation(summary = "학년별 순위 투표 현황 (MASTER)", description = """
            해당 학년의 투표 대상 선생님과 각자의 투표 여부를 반환한다.
            - 대상: 투표할 수 있는 선생님(`adminRole` = MAJOR_TEACHER·GENERAL_TEACHER·MASTER) 전체 + 그 학년에 표가 남아 있는 계정. 표를 남긴 뒤 역할을 잃었거나 VOID로 바뀐 계정도 `voted=true`로 포함되므로 totalCount가 현재 선생님 수보다 클 수 있다. 사용자 정보를 찾을 수 없는 계정은 name이 null이다.
            - `voted`: 그 학년에 저장된 표가 하나라도 있으면 true. 세 칸을 모두 지우면 다시 false.
            - `votedAt`: 그 학년 투표를 마지막으로 저장한 시각. voted가 false이면 null.
            - 정렬: 투표한 선생님 먼저, 그 안에서 이름 오름차순(이름이 없으면 맨 뒤) → 사용자 ID 오름차순.
            - 누가 어느 팀을 골랐는지(프로젝트, 1·2·3등)는 내려주지 않는다.
            - 학년에서 빠진 팀에만 표가 있어도 voted=true다. 이런 표는 `GET /api/score/vote/result`에서 세지 않으므로 결과 집계와 다를 수 있다.
            투표 기간과 무관하게 조회할 수 있다. 아이디어 페스티벌 담당(`adminRole=MASTER`) 선생님만 호출할 수 있다. 다른 선생님·VOID·역할이 없는 관리자는 403.
            검사 순서: 권한 → 학년. 그래서 MASTER가 아닌 관리자가 잘못된 학년을 보내면 403이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공. 대상이 없으면 teachers 빈 배열"),
            @ApiResponse(responseCode = "400", description = "grade 누락, 숫자가 아님, 1·2가 아님"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자")
    })
    @GetMapping("/voters")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GetTeacherRankVoterListResponse> getVoters(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(teacherRankVoteService.getVoters(user, grade));
    }
}
