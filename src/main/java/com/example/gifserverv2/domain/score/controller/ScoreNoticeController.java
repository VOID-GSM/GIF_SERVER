package com.example.gifserverv2.domain.score.controller;

import com.example.gifserverv2.domain.score.dto.response.GetScoreNoticeResponse;
import com.example.gifserverv2.domain.score.service.ScoreNoticeService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "성적 공지", description = "MASTER가 현재 선생님 순위 투표 결과로 성적을 공지(학년별 순위 스냅샷 저장)하면 학생·선생님이 공지된 결과를 조회한다. 순위 규칙은 `순위 투표` 태그 참고.")
@RestController
@RequestMapping("/api/score/notice")
public class ScoreNoticeController {

    private final ScoreNoticeService scoreNoticeService;

    public ScoreNoticeController(ScoreNoticeService scoreNoticeService) {
        this.scoreNoticeService = scoreNoticeService;
    }

    @Operation(summary = "성적 공지 (MASTER)", description = """
            현재 투표 결과로 학년별 순위 스냅샷을 저장하고 모든 사용자에게 알림을 보낸다. 다시 호출하면 새 공지가 생기고 조회 시 가장 최근 공지가 보인다.
            - 학년 1 → 2 순서, 학년 안에서는 순위 순서로 담긴다. 1학년·2학년 어디에도 속하지 않는 프로젝트(팀원 없음 등)는 빠진다. 팀원 학년이 섞인 프로젝트는 학년마다 한 줄씩 나올 수 있다.
            - 득표 총점 = 1등 표 × 5 + 2등 표 × 3 + 3등 표 × 1. 순위는 총점 → 1등 표 수 → 2등 표 수 순으로 비교하고, 셋이 모두 같으면 같은 순위(`isTied=true`)다.
            - 이미 확정한 인기상은 이 공지의 심사 1·2·3등을 빼고 다시 확정한다(득표수·팀 정보도 지금 값으로 다시 저장). 워스트상은 그대로다.
            - 인기상 결과를 공개해 둔 상태(`popularPublished=true`)면 투표 기간이 남아 있어도 이때부터 인기상 투표가 닫힌다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "공지 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "선생님이 아니거나 MASTER가 아님"),
            @ApiResponse(responseCode = "409", description = "인기상 설정 저장과 겹침(`SETTINGS_CONFLICT`, 다시 시도). 공지도 저장되지 않는다"),
            @ApiResponse(responseCode = "500", description = "공지 저장 실패")
    })
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> publish(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        scoreNoticeService.publish(currentUser);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "최근 성적 공지 조회", description = """
            학생·선생님 모두 호출할 수 있다. 공지가 없으면 `isPublished=false`, `scores=[]`를 반환한다.
            #350(순위 투표) 이후 공지는 `scores`에 학년·순위·득표 총점·1·2·3등 표 수·공동 여부가 담긴다. 그 이전 공지에서는 이 필드들이 null이고 `averageScore`(선생님 총점 평균)·`scoreCount`만 의미가 있다.
            `popular`/`worst`(#352): 학년별 인기상·워스트상 수상팀이 담긴다(공개했지만 표가 없으면 빈 배열).
            - `popular`: 성적 공지가 발행(`isPublished=true`)되고 MASTER가 공개했을 때만 담긴다. 그 전에는 null.
            - `worst`: MASTER가 공개하면 성적 공지 유무(`isPublished`)와 상관없이 담긴다. 그 전에는 null.
            - 수상팀만 담는다(탈락팀 득표·선생님 심사 값은 공개하지 않는다). 순서는 학년 1 → 2, 학년 안에서 프로젝트 ID 순.
            - 인기상은 심사 1·2·3등을 뺀 팀에서 득표 → 선생님 심사 총점 → 1등 표 → 2등 표 순으로 정하고, 넷이 모두 같으면 공동 수상. 워스트상은 득표가 같으면 모두 수상. 공동 수상이면 `isTied=true`. 동점에서 MASTER가 한 팀을 정했으면 그 팀만 담고 `isTied=false`.
            - 득표수 공개(`showVoteCount`)를 끄면 `voteCount`·`voteRate`는 null.
            - 투표가 끝나기 전에 공개했으면 끝날 때까지 실시간 1위이고, 투표가 끝나면 그때의 수상팀으로 확정한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자")
    })
    @GetMapping
    public ResponseEntity<GetScoreNoticeResponse> getCurrent() {
        return ResponseEntity.ok(scoreNoticeService.getCurrentNotice());
    }
}