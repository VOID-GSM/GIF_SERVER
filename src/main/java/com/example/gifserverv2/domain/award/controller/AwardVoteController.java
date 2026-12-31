package com.example.gifserverv2.domain.award.controller;

import com.example.gifserverv2.domain.award.dto.request.CreateAwardVoteRequest;
import com.example.gifserverv2.domain.award.dto.response.GetAwardCandidateResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardVoteResponse;
import com.example.gifserverv2.domain.award.dto.response.GetAwardWinnersResponse;
import com.example.gifserverv2.domain.award.service.AwardResultService;
import com.example.gifserverv2.domain.award.service.AwardVoteService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "인기상·워스트상 투표", description = """
        학생·선생님·외부 사용자가 상마다 1학년 1팀, 2학년 1팀을 고른다(투표자 학년과 상관없이 두 학년 모두 투표할 수 있다). 같은 상·학년에 다시 투표하면 고른 팀이 바뀐다(덮어쓰기, 철회 없음).
        학생은 자기 팀에 투표할 수 없다. 투표자 유형별 허용·워스트상 사용·투표 기간은 MASTER 설정(`인기상·워스트상 설정·결과` 태그)을 따른다.
        외부 사용자는 이름·휴대전화번호 입력(`POST /api/auth/external/profile`)을 마쳐야 투표할 수 있다(안 했으면 403 `PROFILE_REQUIRED`).
        인기상은 득표 → 선생님 심사 결과(총점 → 1등 표 → 2등 표) 순으로 정하되 심사 1·2·3등 팀은 빼고, 워스트상은 득표가 같으면 모두 수상한다.
        학년 소속은 팀원 학번 첫 자리로 판정한다(프로젝트 목록의 학년 필터와 같은 기준). 팀원 학년이 섞인 팀은 두 학년 모두의 후보다.""")
@RestController
@RequestMapping("/api/award")
@RequiredArgsConstructor
public class AwardVoteController {

    private final AwardVoteService awardVoteService;
    private final AwardResultService awardResultService;

    @Operation(summary = "학년별 후보 팀 목록", description = """
            해당 학년의 후보 팀을 프로젝트 ID 오름차순으로 반환한다. 후보가 없으면 빈 배열.
            - `summary`는 저장된 한국어 AI 요약이다. 아직 만들지 않았으면 null이고, 이 API는 요약을 새로 만들지 않는다.
            - `isMyTeam`은 호출자가 그 팀 팀원이면 true다(선생님·외부 사용자는 항상 false). 학생 화면은 이 카드를 비활성화한다.
            로그인한 모든 사용자(학생·관리자·외부 사용자, 프로필 미입력 포함)가 호출할 수 있다. 투표 기간·설정과 무관하게 조회된다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "grade 누락, 숫자가 아님, 1·2가 아님(`INVALID_GRADE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음")
    })
    @GetMapping("/candidates")
    public ResponseEntity<List<GetAwardCandidateResponse>> getCandidates(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "학년 (1 또는 2)", example = "1", required = true) @RequestParam Integer grade) {
        return ResponseEntity.ok(awardVoteService.getCandidates(user, grade));
    }

    @Operation(summary = "내 투표 현황 조회", description = """
            내가 상·학년별로 고른 프로젝트 ID와 지금 열린 상·기간을 반환한다.
            - `votes`에는 모든 상 종류(POPULAR, WORST)가 키로 들어간다. 안 고른 상은 `{}`, 안 고른 학년 키는 없다. 예: `{"POPULAR":{"1":12,"2":34},"WORST":{}}`
            - 설정이 꺼져도 이미 저장한 표는 그대로 보인다. 고른 팀이 나중에 학년에서 빠져도 그대로 보인다.
            - `enabledTypes`: 투표를 받는 상. 인기상은 결과가 공지되기 전까지, 워스트상은 MASTER가 켰을 때만 들어간다.
            - 인기상 결과가 공지되면(성적 공지 발행 + 인기상 결과 공개) 투표 기간이 남아 있어도 인기상 투표가 닫힌다. 워스트상도 꺼져 있으면 `isOpen`이 false, `endAt`이 닫힌 시각이다.
            - `voterEnabled`: 내 계정 유형(`accountType`)의 투표가 허용됐는지. VOID 계정과 adminRole이 없는 관리자는 항상 false.
            - 상별 투표 가능 여부 = `voterEnabled && isOpen && enabledTypes에 그 상이 있음`(외부 사용자는 `GET /api/users/me`의 `profileCompleted`도 true여야 함). 서버는 저장할 때 다시 검사한다.
            로그인한 모든 사용자가 호출할 수 있다. 한 번도 투표하지 않았어도 200이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음")
    })
    @GetMapping("/vote")
    public ResponseEntity<GetAwardVoteResponse> getMyVote(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(awardVoteService.getMyVote(user));
    }

    @Operation(summary = "투표 저장 (상·학년 단위 1표, 덮어쓰기)", description = """
            고른 상(`type`)·학년(`grade`)에 `projectId` 한 팀을 저장한다. 그 상·학년에 이미 표가 있으면 팀만 바꾼다. 다른 상·학년의 표는 바뀌지 않는다. 이미 표가 있을 때 같은 본문을 다시 보내면 결과가 같다.
            - 그 상·학년의 첫 투표를 동시에 두 번 보내면 표는 1개만 저장되고 한쪽은 409 `VOTE_CONFLICT`다. 다시 조회(`GET /api/award/vote`)하면 저장된 표가 보인다.
            - `grade`는 고른 팀의 학년이다(투표자 학년이 아님). 1학년 학생이 2학년 팀에 투표할 수 있다.
            - 학생은 자기 팀에 투표할 수 없다(`OWN_TEAM_VOTE`).
            - 인기상과 워스트상에 같은 팀을 고를 수 없다(`SAME_TEAM_VOTE`). 두 상의 팀을 서로 바꾸려면 한쪽을 먼저 다른 팀으로 옮겨야 한다. 워스트상이 꺼져 있으면 전에 저장한 워스트상 표는, 인기상 결과가 공지됐으면 인기상 표는 검사하지 않는다.
            - 투표 기간은 설정의 `startAt` ~ `endAt`(양 끝 포함, 서버 시각 KST). 설정을 저장한 적이 없으면 그해 기본 기간(12월 28일 10:00 ~ 12월 29일 23:59:59)이다. 투표자 유형(학생·선생님·외부 사용자)은 MASTER가 켜야 하며, 설정이 없으면 모두 꺼져 있어 403 `VOTER_TYPE_DISABLED`.
            - 워스트상은 MASTER가 켰을 때만 투표할 수 있다.
            - 인기상 결과가 공지되면(성적 공지 발행 + 인기상 결과 공개) 투표 기간이 남아 있어도 인기상에 투표할 수 없다(`AWARD_TYPE_DISABLED`).
            - 외부 사용자는 이름·휴대전화번호 입력(`POST /api/auth/external/profile`)을 마쳐야 한다.
            - 투표 철회(삭제)는 없다.
            투표할 수 있는 계정: 학생, 선생님(`adminRole` = MAJOR_TEACHER·GENERAL_TEACHER·MASTER), 외부 사용자. VOID 계정과 adminRole이 없는 관리자는 403 `VOTER_NOT_ALLOWED`.
            검사 순서: 본문 형식·필수값·grade 범위(400) → 투표 가능한 계정(403 `VOTER_NOT_ALLOWED`) → 내 계정 유형 허용(403 `VOTER_TYPE_DISABLED`) → 투표 기간(400 `OUT_OF_VOTING_PERIOD`) → 상 사용·결과 공지(400 `AWARD_TYPE_DISABLED`) → 프로젝트 존재(404 `PROJECT_NOT_FOUND`) → 학년 소속(400 `PROJECT_NOT_IN_GRADE`) → 자기 팀(400 `OWN_TEAM_VOTE`) → 다른 상에 고른 팀(400 `SAME_TEAM_VOTE`) → 외부 사용자 프로필(403 `PROFILE_REQUIRED`) → 저장(409 `VOTE_CONFLICT`).
            응답은 저장 직후 전체 투표 현황(`GET /api/award/vote`와 같은 모양)이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공. 저장 직후 내 투표 현황"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류, type이 POPULAR·WORST가 아님, 필수값 누락, grade가 1·2가 아님, 투표 기간이 아님(`OUT_OF_VOTING_PERIOD`), 워스트상 투표가 꺼졌거나 인기상 결과가 이미 공지됨(`AWARD_TYPE_DISABLED`), 해당 학년의 프로젝트가 아님(`PROJECT_NOT_IN_GRADE`), 자기 팀(`OWN_TEAM_VOTE`), 다른 상에 이미 고른 팀(`SAME_TEAM_VOTE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "VOID 계정·adminRole 없는 관리자(`VOTER_NOT_ALLOWED`), 내 계정 유형의 투표가 꺼짐(`VOTER_TYPE_DISABLED`), 외부 사용자 프로필 미입력(`PROFILE_REQUIRED`)"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 프로젝트(`PROJECT_NOT_FOUND`)"),
            @ApiResponse(responseCode = "409", description = "같은 사용자의 첫 투표 동시 저장 충돌(`VOTE_CONFLICT`). 다시 시도")
    })
    @PutMapping("/vote")
    public ResponseEntity<GetAwardVoteResponse> saveMyVote(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateAwardVoteRequest request) {
        return ResponseEntity.ok(awardVoteService.saveMyVote(user, request));
    }

    @Operation(summary = "공개된 수상팀 조회", description = """
            MASTER가 결과를 공개한 상의 수상팀만 반환한다. 성적 공지(`GET /api/score/notice`)의 `popular`·`worst`와 같은 값이다.
            - `popular`: 성적 공지를 발행했고 인기상 결과를 공개했을 때만 배열, 아니면 null.
            - `worst`: 워스트상 결과를 공개했을 때만 배열, 아니면 null.
            - 공개했는데 득표가 없으면 빈 배열. 학년 1 → 2, 학년 안에서 프로젝트 ID 순. 탈락팀·심사 점수는 주지 않는다.
            - 동점이면 모두 나가고, MASTER가 한 팀을 정했으면 그 팀만 나간다(`isTied=false`).
            - `voteCount`·`voteRate`는 득표수 공개(`showVoteCount`)가 켜졌을 때만 값이 있다.
            - 워스트상은 투표가 끝나기 전에 공개했으면 끝날 때까지 실시간 1위다. 인기상은 결과가 공지되면 투표가 닫힌다. 투표가 닫히고 30초가 지나면 수상팀·득표수를 확정하며, 그 뒤에는 순위 투표·팀 구성이 바뀌어도 바뀌지 않는다.
            로그인한 모든 사용자(학생·관리자·외부 사용자, 프로필 미입력 포함)가 호출할 수 있다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음")
    })
    @GetMapping("/winner")
    public ResponseEntity<GetAwardWinnersResponse> getWinners() {
        return ResponseEntity.ok(awardResultService.getPublicWinners());
    }
}
