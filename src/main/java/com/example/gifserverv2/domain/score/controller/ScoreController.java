package com.example.gifserverv2.domain.score.controller;

import com.example.gifserverv2.domain.score.dto.request.*;
import com.example.gifserverv2.domain.score.dto.response.GetEvaluationPeriodResponse;
import com.example.gifserverv2.domain.score.dto.response.GetProjectFieldAverageResponse;
import com.example.gifserverv2.domain.score.entity.Score;
import com.example.gifserverv2.domain.score.service.*;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.example.gifserverv2.domain.score.dto.response.GetScoreRankResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.example.gifserverv2.domain.score.dto.response.GetDetailScoreResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

@Tag(name = "점수 (영역별 채점)", description = """
        **사용 중단(#350):** 영역별 채점 API(`/major`, `/report`, `/social`)는 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 순위·공지에 반영되지 않는다. 프로젝트 순위(`/rank`)와 평가 기간(`/period`)은 계속 쓴다.

        선생님이 프로젝트를 전공(MAJOR)·보고서(REPORT)·사회(SOCIAL) 영역으로 나누어 채점한다.
        - 전공: `adminRole` = MAJOR_TEACHER 또는 MASTER
        - 보고서: 학년부장(`gradeHead=true`)
        - 사회: `adminRole` = GENERAL_TEACHER

        점수는 (프로젝트, 선생님)마다 한 건이며 영역별 저장 API는 해당 영역 항목만 바꾼다. 점수 값의 범위는 서버에서 검사하지 않는다.
        평가 기간 밖에는 저장할 수 없다.""")
@RestController
@RequestMapping("/api/score")
@RequiredArgsConstructor
public class ScoreController {

    private final MajorScoreService majorScoreService;
    private final ReportScoreService reportScoreService;
    private final SocialScoreService socialScoreService;
    private final ScoreNoticeService scoreNoticeService;
    private final ScoreQueryService scoreQueryService;
    private final EvaluationPeriodService evaluationPeriodService;

    private String evaluatorId(AuthenticatedUser user) {
        return user.userId().toString();
    }

    @Deprecated
    @Operation(summary = "전공 점수 저장 (MAJOR_TEACHER·MASTER)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            MAJOR_TEACHER·MASTER만 채점할 수 있다. VOID 계정은 채점할 수 없다.
            로그인한 선생님 기준으로 해당 프로젝트 점수가 없으면 만들고, 있으면 전공 항목만 덮어쓴다. `technicalCompleteness`, `socialValueMajor`, `aiUtilityMajorScore`, `presentationMajor`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, projectId 또는 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 MAJOR_TEACHER·MASTER가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트"),
            @ApiResponse(responseCode = "409", description = "같은 선생님의 첫 채점이 동시에 들어옴")
    })
    @PostMapping("/major")
    public ResponseEntity<Void> createMajor(@AuthenticationPrincipal AuthenticatedUser user,
                                            @RequestBody CreateMajorScoreRequest request) {
        majorScoreService.createMajor(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @Deprecated
    @Operation(summary = "전공 점수 수정 (MAJOR_TEACHER·MASTER)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            이미 저장한 내 전공 점수를 수정한다. 점수가 없으면 404이므로 처음에는 POST로 저장한다. `technicalCompleteness`, `socialValueMajor`, `aiUtilityMajorScore`, `presentationMajor`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 MAJOR_TEACHER·MASTER가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트 또는 저장된 내 점수 없음")
    })
    @PatchMapping("/major/{projectId}")
    public ResponseEntity<Void> updateMajor(@AuthenticationPrincipal AuthenticatedUser user,
                                            @Parameter(description = "프로젝트 ID", example = "1") @PathVariable("projectId") Long projectId,
                                            @RequestBody PatchMajorScoreRequest request) {
        majorScoreService.updateMajor(projectId, request, user);
        return ResponseEntity.noContent().build();
    }

    @Deprecated
    @Operation(summary = "내 전공 점수 조회 (선생님)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            로그인한 선생님이 해당 프로젝트에 매긴 점수 한 건을 반환한다(다른 영역 점수도 함께 담긴다). 아직 채점하지 않았으면 모든 값이 null(`rank`는 0)인 객체를 반환한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트")
    })
    @GetMapping("/major")
    public ResponseEntity<GetDetailScoreResponse> getMajor(@AuthenticationPrincipal AuthenticatedUser user,
                                                           @Parameter(description = "프로젝트 ID", example = "1") @RequestParam Long projectId) {
        Score score = majorScoreService.getMajor(projectId, user);
        return ResponseEntity.ok(new GetDetailScoreResponse(score));
    }

    @Deprecated
    @Operation(summary = "보고서 점수 저장 (학년부장)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            학년부장만 채점할 수 있다. VOID 계정은 채점할 수 없다.
            로그인한 선생님 기준으로 해당 프로젝트 점수가 없으면 만들고, 있으면 보고서 항목만 덮어쓴다. `reportWriting`, `reportContent`, `aiUsagePlan`, `creativity`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, projectId 또는 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 학년부장가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트"),
            @ApiResponse(responseCode = "409", description = "같은 선생님의 첫 채점이 동시에 들어옴")
    })
    @PostMapping("/report")
    public ResponseEntity<Void> createReport(@AuthenticationPrincipal AuthenticatedUser user,
                                             @RequestBody CreateReportScoreRequest request) {
        reportScoreService.createReport(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @Deprecated
    @Operation(summary = "보고서 점수 수정 (학년부장)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            이미 저장한 내 보고서 점수를 수정한다. 점수가 없으면 404이므로 처음에는 POST로 저장한다. `reportWriting`, `reportContent`, `aiUsagePlan`, `creativity`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 학년부장가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트 또는 저장된 내 점수 없음")
    })
    @PatchMapping("/report/{projectId}")
    public ResponseEntity<Void> updateReport(@AuthenticationPrincipal AuthenticatedUser user,
                                             @Parameter(description = "프로젝트 ID", example = "1") @PathVariable("projectId") Long projectId,
                                             @RequestBody PatchReportScoreRequest request) {
        reportScoreService.updateReport(projectId, request, user);
        return ResponseEntity.noContent().build();
    }

    @Deprecated
    @Operation(summary = "내 보고서 점수 조회 (선생님)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            로그인한 선생님이 해당 프로젝트에 매긴 점수 한 건을 반환한다(다른 영역 점수도 함께 담긴다). 아직 채점하지 않았으면 모든 값이 null(`rank`는 0)인 객체를 반환한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트")
    })
    @GetMapping("/report")
    public ResponseEntity<GetDetailScoreResponse> getReport(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @Parameter(description = "프로젝트 ID", example = "1") @RequestParam Long projectId) {
        Score score = reportScoreService.getReport(projectId, user);
        return ResponseEntity.ok(new GetDetailScoreResponse(score));
    }

    @Deprecated
    @Operation(summary = "사회 점수 저장 (GENERAL_TEACHER)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            GENERAL_TEACHER만 채점할 수 있다. VOID 계정은 채점할 수 없다.
            로그인한 선생님 기준으로 해당 프로젝트 점수가 없으면 만들고, 있으면 사회 항목만 덮어쓴다. `userExperience`, `socialValueCommunity`, `aiUtilizationCommunity`, `presentationCommunity`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "저장 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, projectId 또는 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 GENERAL_TEACHER가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트"),
            @ApiResponse(responseCode = "409", description = "같은 선생님의 첫 채점이 동시에 들어옴")
    })
    @PostMapping("/social")
    public ResponseEntity<Void> createSocial(@AuthenticationPrincipal AuthenticatedUser user,
                                             @RequestBody CreateSocialScoreRequest request) {
        socialScoreService.createSocial(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @Deprecated
    @Operation(summary = "사회 점수 수정 (GENERAL_TEACHER)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            이미 저장한 내 사회 점수를 수정한다. 점수가 없으면 404이므로 처음에는 POST로 저장한다. `userExperience`, `socialValueCommunity`, `aiUtilizationCommunity`, `presentationCommunity`는 모두 필수다.
            평가 기간(기본: 12월 28일 00:00 ~ 12월 29일 23:59:59, 시작일은 MASTER가 변경)에만 저장할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "평가 기간이 아님, 점수 누락"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 GENERAL_TEACHER가 아님, VOID 계정"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트 또는 저장된 내 점수 없음")
    })
    @PatchMapping("/social/{projectId}")
    public ResponseEntity<Void> updateSocial(@AuthenticationPrincipal AuthenticatedUser user,
                                             @Parameter(description = "프로젝트 ID", example = "1") @PathVariable("projectId") Long projectId,
                                             @RequestBody PatchSocialScoreRequest request) {
        socialScoreService.updateSocial(projectId, request, user);
        return ResponseEntity.noContent().build();
    }

    @Deprecated
    @Operation(summary = "내 사회 점수 조회 (선생님)", deprecated = true, description = """
            **사용 중단(#350):** 심사가 선생님 순위 투표(`/api/score/vote`)로 바뀌어 이 API의 점수는 순위·공지에 반영되지 않는다.

            로그인한 선생님이 해당 프로젝트에 매긴 점수 한 건을 반환한다(다른 영역 점수도 함께 담긴다). 아직 채점하지 않았으면 모든 값이 null(`rank`는 0)인 객체를 반환한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트")
    })
    @GetMapping("/social")
    public ResponseEntity<GetDetailScoreResponse> getSocial(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @Parameter(description = "프로젝트 ID", example = "1") @RequestParam Long projectId) {
        Score score = socialScoreService.getSocial(projectId, user);
        return ResponseEntity.ok(new GetDetailScoreResponse(score));
    }

    @Operation(summary = "전체 프로젝트 영역별 평균 (선생님)", description = "모든 프로젝트에 대해 채점한 선생님들의 영역별 합계 평균을 반올림한 정수로 반환한다. 채점이 없으면 0이다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님")
    })
    @GetMapping("/projects/averages")
    public ResponseEntity<List<GetProjectFieldAverageResponse>> getAllProjectFieldAverages(
            @AuthenticationPrincipal AuthenticatedUser user) {

        return ResponseEntity.ok(scoreQueryService.getAllProjectFieldAverages(user));
    }

    @Operation(summary = "프로젝트 영역별 평균 (선생님)", description = "한 프로젝트의 영역별 합계 평균을 반올림한 정수로 반환한다. `grandTotalAverage`는 세 영역 평균의 평균이다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트")
    })
    @GetMapping("/projects/{projectId}/averages")
    public ResponseEntity<GetProjectFieldAverageResponse> getProjectFieldAverages(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "프로젝트 ID", example = "1") @PathVariable("projectId") Long projectId) {

        GetProjectFieldAverageResponse response = scoreQueryService.getProjectFieldAverages(projectId, user);
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "프로젝트 순위 (순위 투표 기준)", description = """
            선생님 순위 투표(`/api/score/vote`)의 득표로 순위를 매긴다(항목 채점 점수는 쓰지 않는다).
            - 아이디어 페스티벌 담당(`adminRole=MASTER`) 관리자: 실시간 득표로 계산한 순위를 받는다.
            - 학생·그 밖의 관리자(다른 선생님·VOID·역할 없음): 성적 공지(`POST /api/score/notice`)가 발행된 뒤에만 받을 수 있고, 가장 최근 공지의 스냅샷 순위를 받는다. 공지 후에 표가 바뀌어도 공개된 순위는 바뀌지 않는다. 공지 전에는 403. 순위 투표(#350) 이전 형식의 공지만 있으면 빈 배열이다.
            - `totalScore` = 1등 표 × 5 + 2등 표 × 3 + 3등 표 × 1
            - 순위: 총점 → 1등 표 수 → 2등 표 수 순으로 비교하고, 셋이 모두 같으면 같은 순위다(다음 순위는 건너뜀, 1, 1, 3). 그래서 총점이 같아도 순위가 다를 수 있다.
            - 표가 없는 팀은 0점으로 포함된다.
            - MASTER 실시간 순위: `grade`를 주면 그 학년 프로젝트와 그 학년 표만, 생략하면 전체 프로젝트와 모든 학년 표를 합산한다. 투표는 1·2학년만 받으므로 그 밖의 학년은 모든 팀이 0점이다.
            - 스냅샷 순위: 공지에 담긴 1·2학년별 순위다. `grade`를 생략하면 1학년 → 2학년 순으로 이어서 주고, `rank`는 학년 안 순위다.
            `rank`를 주면 그 순위의 팀만 반환한다. 1등 표·2등 표 수와 공동 여부는 `/api/score/vote/result`(MASTER 전용)에서 볼 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공. 프로젝트가 없으면 빈 배열"),
            @ApiResponse(responseCode = "400", description = "grade 또는 rank가 숫자가 아님"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자, 또는 성적 공지가 발행되기 전의 학생·MASTER가 아닌 관리자(`순위가 아직 공개되지 않았습니다.`)")
    })
    @GetMapping("/rank")
    public ResponseEntity<List<GetScoreRankResponse>> getRank(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "학년 (선택). 생략 시 전체", example = "2") @RequestParam(required = false) Integer grade,
            @Parameter(description = "조회할 순위 (선택)", example = "1") @RequestParam(required = false) Integer rank) {

        return ResponseEntity.ok(scoreNoticeService.getRankByGradeAndRank(user, grade, rank));
    }

    @Operation(summary = "평가 기간 조회 (관리자)", description = """
            영역별 평가 기간을 MAJOR, REPORT, SOCIAL, VOTE(순위 투표) 순서로 모두 반환한다.
            설정된 적이 없는 영역은 기본 기간(올해 12월 28일 00:00 ~ 12월 29일 23:59:59, VOTE는 12월 1일 00:00부터)을 `isDefault=true`로 돌려준다. 저장·투표 검사도 같은 기본값을 쓴다.
            `isOpen`은 서버 시각 기준으로 지금 기간 안인지다. 작년에 설정한 기간은 작년 날짜 그대로 보인다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자)")
    })
    @GetMapping("/period")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<GetEvaluationPeriodResponse>> getPeriods() {
        return ResponseEntity.ok(evaluationPeriodService.getPeriods());
    }

    @Operation(summary = "평가 시작일 설정 (MASTER)", description = "영역별 평가 시작일을 바꾼다. `category`에 VOTE를 주면 순위 투표 기간이다. 마감은 올해 12월 29일 23:59:59로 고정이며 시작일은 그보다 이전이어야 한다. MASTER가 아니면 **400**을 응답한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "설정 성공"),
            @ApiResponse(responseCode = "400", description = "MASTER가 아님, 값 누락, 시작일이 마감 이후"),
            @ApiResponse(responseCode = "403", description = "선생님이 아님")
    })
    @PostMapping("/period")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> updatePeriod(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateEvaluationStartDateRequest request) {

        evaluationPeriodService.updateStartDate(
                currentUser,
                request.getCategory(),
                request.getStartDate()
        );
        return ResponseEntity.ok().build();
    }
}
