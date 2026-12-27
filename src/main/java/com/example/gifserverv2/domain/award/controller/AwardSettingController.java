package com.example.gifserverv2.domain.award.controller;

import com.example.gifserverv2.domain.award.dto.request.PatchAwardSettingRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardResultResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardSettingResponse;
import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.award.service.AwardResultService;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "인기상·워스트상 설정·결과", description = """
        MASTER가 투표자 유형(학생·선생님·외부 사용자)별 허용, 워스트상 사용, 투표 기간, 결과 공개, 득표수 공개를 정하고 관리자가 결과를 조회한다.
        설정을 한 번도 저장하지 않았으면 모두 꺼짐·기간 없음이라 아무도 투표할 수 없고 아무것도 공개되지 않는다.
        공개된 수상팀은 `GET /api/score/notice`의 `popular`·`worst`로 나간다. 투표 규칙은 `인기상·워스트상 투표` 태그 참고.""")
@RestController
@RequestMapping("/api/award")
@RequiredArgsConstructor
public class AwardSettingController {

    private final AwardSettingService awardSettingService;
    private final AwardResultService awardResultService;

    @Operation(summary = "투표 설정 조회 (MASTER)", description = """
            현재 인기상·워스트상 투표 설정을 반환한다. 한 번도 저장하지 않았으면 모든 boolean이 false, `updatedAt`이 null이다(조회는 설정 행을 만들지 않는다).
            `startAt`·`endAt`은 실제로 적용되는 투표 기간이다. 설정을 한 번도 저장하지 않았으면 조회한 해의 기본 기간(12월 28일 00:00 ~ 12월 29일 23:59:59)을, 기간 없이 저장된 이전 설정이면 마지막으로 저장한 해의 기본 기간을 돌려준다.
            `isOpen`은 지금이 `startAt` ~ `endAt`(양 끝 포함, 서버 시각 KST) 안인지다.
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
            - `startAt`·`endAt`은 서버 시각(KST) `yyyy-MM-ddTHH:mm:ss`이고 양 끝을 포함한다. 저장할 때 넣지 않은 쪽은 지금 적용되는 기본 기간(12월 28일 00:00 ~ 12월 29일 23:59:59)으로 채워 저장한다. 해가 바뀌어도 저장된 기간은 그대로다. 한 번 저장된 시각을 null로 지울 수는 없다. 투표를 닫으려면 `endAt`을 과거로 둔다. 투표자 유형을 꺼도 그 유형이 이미 한 표는 결과에 그대로 센다.
            - 병합한 값(넣지 않은 쪽은 기본 기간) 기준으로 `startAt`이 `endAt`보다 이전이어야 한다.
            - `popularPublished`·`worstPublished`는 투표 종료(`endAt` 이후) 뒤에만 true일 수 있다. 공개 상태에서 `endAt`을 미래로 옮기려면 먼저 비공개로 바꿔야 한다.
            - `showVoteCount`를 끄면 공개 결과의 `voteCount`·`voteRate`가 null로 나간다.
            검사 순서: 본문 형식 → 권한(MASTER) → 기간 앞뒤 → 공개 시점. 검증에 실패하면 아무것도 바뀌지 않는다. 응답은 저장 직후 값이다.
            MASTER 선생님만 호출할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공. 저장 직후 설정"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류(날짜 형식 등), 시작 시각이 종료 시각보다 이전이 아님(`INVALID_VOTING_PERIOD`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), MASTER가 아닌 관리자(`SETTINGS_FORBIDDEN`)"),
            @ApiResponse(responseCode = "409", description = "투표가 끝나기 전 결과 공개(`PUBLISH_WHILE_VOTING`), 동시 저장 충돌(`SETTINGS_CONFLICT`, 다시 시도)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/settings")
    public ResponseEntity<GetAwardSettingResponse> patchSettings(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody PatchAwardSettingRequest request) {
        return ResponseEntity.ok(awardSettingService.patchSettings(user, request));
    }

    @Operation(summary = "인기상·워스트상 투표 결과 (관리자)", description = """
            해당 상·학년의 모든 후보(0표 포함)를 순위 순으로 반환한다. 투표 기간 중에도 실시간으로 조회할 수 있다.
            - 인기상: 득표수 → 선생님 심사 총점 → 심사 1등 표 수 → 심사 2등 표 수 순으로 비교한다. 넷이 모두 같으면 공동 수상(같은 rank, `isTied=true`). 최다 득표 동점을 심사로 가렸으면 `decidedByJudging=true`.
            - 워스트상: 득표수만 비교하고 득표가 같으면 모두 수상한다. `judging*` 필드는 null, `decidedByJudging`은 항상 false.
            - 순위는 1, 1, 3 방식이고 같은 순위끼리는 프로젝트 ID 오름차순이다.
            - 득표율 = 득표수 × 100 / `totalVotes`, 소수 첫째 자리 반올림. 표가 없으면 `winnerProjectIds=[]`, 모든 득표율 0.0.
            - 학년에서 빠진 팀에 들어간 표는 세지 않는다. 투표자 유형을 꺼도 그 유형이 이미 한 표는 센다.
            - 심사 결과는 선생님 순위 투표의 실시간 득표라 아이디어 페스티벌 담당(`adminRole=MASTER`)에게만 보여 준다. 그 밖의 관리자에게는 인기상도 `judging*` 필드가 null이고, `rank`·`isTied`·순서를 득표수로만 매긴다(득표가 같으면 공동 순위, 프로젝트 ID 오름차순). 수상팀(`winnerProjectIds`·`isWinner`)과 `decidedByJudging`은 심사까지 반영한 실제 결과 그대로다. 그래서 `rank=1`·`isTied=true`여도 수상하지 않은 팀이 있을 수 있으니 수상 여부는 `isWinner`로 판단한다.
            관리자 중 역할(adminRole)이 있는 계정만 호출할 수 있다. VOID 계정도 조회할 수 있고, 역할이 아직 없는 관리자는 403 `RESULT_FORBIDDEN`. 검사 순서: 파라미터 형식 → 역할 확인 → grade 1·2.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "type·grade 누락, type이 POPULAR·WORST가 아님, grade가 숫자가 아님, 1·2가 아님(`INVALID_GRADE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "관리자가 아님(학생·외부 사용자), 역할(adminRole)이 없는 관리자(`RESULT_FORBIDDEN`)")
    })
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/result")
    public ResponseEntity<GetAwardResultResponse> getResult(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "상 종류", example = "POPULAR", required = true) @RequestParam AwardType type,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(awardResultService.getResult(user, type, grade));
    }
}
