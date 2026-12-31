package com.example.gifserverv2.domain.award.controller;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardWinnerRequest;
import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardSettingResponse;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.award.service.AwardTieDecisionService;
import com.example.gifserverv2.domain.award.service.AwardSettingService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "인기상·워스트상 설정·결과", description = """
        MASTER가 투표자 유형(학생·선생님·외부 사용자)별 허용, 워스트상 사용, 투표 기간, 결과 공개, 득표수 공개를 정하고 결과를 조회한다.
        설정을 한 번도 저장하지 않았으면 투표자 유형·워스트상·결과 공개·득표수 공개는 모두 꺼져 있어 아무도 투표할 수 없고 아무것도 공개되지 않는다. 투표 기간은 그해 기본 기간(12월 28일 10:00 ~ 12월 29일 23:59:59)이 적용된다.
        공개된 수상팀은 `GET /api/score/notice`의 `popular`·`worst`로 나간다. 투표 규칙은 `인기상·워스트상 투표` 태그 참고.""")
@RestController
@RequestMapping("/api/award")
@RequiredArgsConstructor
public class AwardSettingController {

    private final AwardSettingService awardSettingService;
    private final AwardResultService awardResultService;
    private final AwardTieDecisionService awardTieDecisionService;

    @Operation(summary = "투표 설정 조회 (MASTER)", description = """
            현재 인기상·워스트상 투표 설정을 반환한다. 한 번도 저장하지 않았으면 모든 boolean이 false, `updatedAt`이 null이다(조회는 설정 행을 만들지 않는다).
            `startAt`·`endAt`은 실제로 적용되는 투표 기간이다. 설정을 한 번도 저장하지 않았으면 조회한 해의 기본 기간(12월 28일 10:00 ~ 12월 29일 23:59:59)을, 기간 없이 저장된 이전 설정이면 마지막으로 저장한 해의 기본 기간을 돌려준다.
            `isOpen`은 지금이 `startAt` ~ `endAt`(양 끝 포함, 서버 시각 KST) 안이고 투표할 수 있는 상이 하나라도 있는지다. 인기상 결과가 공지되면(성적 공지 발행 + `popularPublished`) 기간이 남아 있어도 인기상 투표가 닫힌다.
            MASTER 선생님만 호출할 수 있다. 다른 관리자(VOID 포함)는 403 `SETTINGS_FORBIDDEN`, 학생·외부 사용자는 403.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`SETTINGS_FORBIDDEN`)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/settings")
    public ResponseEntity<GetAwardSettingResponse> getSettings(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(awardSettingService.getSettings(user));
    }

    @Operation(summary = "투표 설정 부분 수정 (MASTER)", description = """
            보낸 필드만 바꾸고 null(또는 생략)인 필드는 기존 값을 유지한다. 빈 본문 `{}`도 허용한다(처음이면 기본값으로 설정 행을 만든다).
            - `startAt`·`endAt`은 서버 시각(KST) `yyyy-MM-ddTHH:mm:ss`이고 양 끝을 포함한다. 저장할 때 넣지 않은 쪽은 지금 적용되는 기본 기간(12월 28일 10:00 ~ 12월 29일 23:59:59)으로 채워 저장한다. 해가 바뀌어도 저장된 기간은 그대로다. 한 번 저장된 시각을 null로 지울 수는 없다. 투표를 닫으려면 `endAt`을 과거로 둔다. 투표자 유형을 꺼도 그 유형이 이미 한 표는 결과에 그대로 센다.
            - 병합한 값(넣지 않은 쪽은 기본 기간) 기준으로 `startAt`이 `endAt`보다 이전이어야 한다.
            - `popularPublished`·`worstPublished`는 투표 시작 전·투표 중에도 true로 바꿀 수 있고, 공개 상태에서도 `endAt`을 미래로 옮길 수 있다.
            - 인기상은 성적 공지를 발행했고 `popularPublished`가 true이면 투표 기간과 상관없이 투표가 닫힌다. `endAt`을 미래로 옮겨도 다시 열리지 않고, `popularPublished`를 false로 바꾸면 기간 안일 때 다시 열린다.
            - 투표 시작 전에 공지한 결과도 똑같이 닫는다. 지난 회차의 성적 공지와 공개 상태가 남아 있으면 새 기간 내내 인기상 투표가 닫혀 있으므로, 새 기간을 열 때 `popularPublished`를 false로 함께 보낸다.
            - `showVoteCount`를 끄면 공개 결과의 `voteCount`·`voteRate`가 null로 나간다.
            - 투표가 끝나기 전에 공개하면(인기상은 성적 공지 발행 전까지) 끝날 때까지 실시간 1위(득표가 없으면 빈 배열)가 보이고, 투표가 끝나고 30초가 지나면 1분쯤 안에 그때의 수상팀(득표수 포함)을 저장해 확정한다. 공지로 닫힌 인기상은 성적 공지를 처음 발행한 시각과 `popularPublished`를 true로 바꾼 시각 중 나중을 종료 시각으로 본다. 종료 뒤 30초가 지나 공개하면 바로 확정하고, 그 전에 공개하면 30초 동안은 실시간 1위가 보인다(종료 직전 투표가 저장될 시간).
            - 확정한 뒤에는 선생님 순위 투표·팀 구성·프로젝트가 바뀌어도 공개된 수상팀은 그대로다. 비공개로 바꾸거나 `endAt`을 미래로 옮겨 투표가 다시 열리면 확정한 수상팀을 지운다. 인기상은 성적 공지를 새로 발행하면 그 공지의 심사 1·2·3등을 빼고 다시 확정한다.
            검사 순서: 본문 형식 → 권한(MASTER) → 기간 앞뒤. 검증에 실패하면 아무것도 바뀌지 않는다. 응답은 저장 직후 값이다.
            MASTER 선생님만 호출할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공. 저장 직후 설정"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류(날짜 형식 등), 시작 시각이 종료 시각보다 이전이 아님(`INVALID_VOTING_PERIOD`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`SETTINGS_FORBIDDEN`)"),
            @ApiResponse(responseCode = "409", description = "동시 저장 충돌(`SETTINGS_CONFLICT`, 다시 시도)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/settings")
    public ResponseEntity<GetAwardSettingResponse> patchSettings(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody PatchAwardSettingRequest request) {
        return ResponseEntity.ok(awardSettingService.patchSettings(user, request));
    }

    @Operation(summary = "인기상·워스트상 투표 결과 (MASTER)", description = """
            해당 상·학년의 모든 후보(0표 포함)를 순위 순으로 반환한다. 투표 기간 중에도 실시간으로 조회할 수 있다.
            - 인기상: 득표수 → 선생님 심사 총점 → 심사 1등 표 수 → 심사 2등 표 수 순으로 비교한다. 넷이 모두 같으면 공동 수상(같은 rank, `isTied=true`). 최다 득표 동점을 심사로 가렸으면 `decidedByJudging=true`.
            - 인기상은 심사 1·2·3등 팀(공동 순위 포함)을 빼고 남은 팀 중 순위가 가장 높은 팀이 받는다. 뺀 팀도 순위·득표는 그대로 나가고 `isExcludedByJudging=true`다. 심사 순위는 마지막 성적 공지 기준이고, 공지 전이면 실시간 순위 투표 기준이다. 공지 뒤에 그 학년에 들어온 팀은 성적 공지를 다시 발행하기 전까지 빼지 않는다. 심사 총점이 0점인 팀은 빼지 않는다.
            - 워스트상: 득표수만 비교하고 득표가 같으면 모두 수상한다. `judging*` 필드는 null, `decidedByJudging`은 항상 false.
            - 순위는 1, 1, 3 방식이고 같은 순위끼리는 프로젝트 ID 오름차순이다.
            - 득표율 = 득표수 × 100 / `totalVotes`, 소수 첫째 자리 반올림. 표가 없으면 `winnerProjectIds=[]`, 모든 득표율 0.0.
            - 학년에서 빠진 팀에 들어간 표는 세지 않는다. 투표자 유형을 꺼도 그 유형이 이미 한 표는 센다.
            실시간 득표와 선생님 심사 점수라 아이디어 페스티벌 담당(`adminRole=MASTER`)만 호출할 수 있다. 다른 선생님·VOID 계정·역할이 없는 관리자는 403 `RESULT_FORBIDDEN`, 학생·외부 사용자는 403. 검사 순서: 파라미터 형식 → 권한(MASTER) → grade 1·2.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "type·grade 누락, type이 POPULAR·WORST가 아님, grade가 숫자가 아님, 1·2가 아님(`INVALID_GRADE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`RESULT_FORBIDDEN`)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/result")
    public ResponseEntity<GetAwardResultResponse> getResult(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "상 종류", example = "POPULAR", required = true) @RequestParam AwardType type,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(awardResultService.getResult(user, type, grade));
    }

    @Operation(summary = "동점일 때 수상팀 결정 (MASTER)", description = """
            투표가 끝나거나 인기상 결과 공지로 닫히고 30초 유예(종료 직전 투표가 저장될 시간)가 지난 뒤 동점인 상·학년의 수상팀을 한 팀으로 정한다. 이미 정한 팀이 있으면 바꾼다. 정할 수 있는 팀은 결과(`GET /api/award/result`)의 `tiedProjectIds`다.
            - 인기상은 심사 1·2·3등을 뺀 팀에서 선생님 심사 결과로 먼저 가르고, 그래도 동점일 때만 정할 수 있다. 워스트상은 득표가 같으면 정할 수 있다.
            - 결과를 공개하기 전에도, 공개한 뒤에도 정할 수 있다. 공개한 뒤에 정하면 공개된 수상팀에 바로 반영된다.
            - 정하지 않으면 동점 팀이 모두 수상팀으로 나간다. 투표가 다시 열리면 그 상에 정한 내용을 지운다.
            검사 순서: 본문 형식 → 권한(MASTER) → 투표 종료 → 동점 여부 → 동점 팀인지. 응답은 정한 뒤의 투표 결과다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공. 정한 뒤의 투표 결과"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류, 필수값 누락, grade가 1·2가 아님, 동점 팀이 아님(`PROJECT_NOT_TIED`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`RESULT_FORBIDDEN`)"),
            @ApiResponse(responseCode = "409", description = "투표가 끝나지 않았거나 종료 뒤 30초가 지나지 않음(`VOTING_NOT_ENDED`), 동점이 아님(`NOT_TIED`), 동시에 들어온 결정 요청(`TIE_DECISION_CONFLICT`)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/result/winner")
    public ResponseEntity<GetAwardResultResponse> decideWinner(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateAwardWinnerRequest request) {
        return ResponseEntity.ok(awardTieDecisionService.decideWinner(user, request));
    }

    @Operation(summary = "동점 수상팀 결정 취소 (MASTER)", description = """
            정한 수상팀을 취소하고 동점 팀 공동 수상으로 되돌린다. 공개된 수상팀에도 바로 반영된다. 정한 팀이 없어도 204다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "취소 성공"),
            @ApiResponse(responseCode = "400", description = "type·grade 누락, type이 POPULAR·WORST가 아님, grade가 1·2가 아님(`INVALID_GRADE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`RESULT_FORBIDDEN`)"),
            @ApiResponse(responseCode = "409", description = "동시에 들어온 결정·취소 요청(`TIE_DECISION_CONFLICT`)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/result/winner")
    public ResponseEntity<Void> cancelWinner(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "상 종류", example = "WORST", required = true) @RequestParam AwardType type,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        awardTieDecisionService.cancelDecision(user, type, grade);
        return ResponseEntity.noContent().build();
    }
}
