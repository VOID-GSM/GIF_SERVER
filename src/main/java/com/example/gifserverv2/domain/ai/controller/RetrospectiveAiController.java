package com.example.gifserverv2.domain.ai.controller;

import com.example.gifserverv2.domain.ai.dto.request.RetrospectiveAiRequest;
import com.example.gifserverv2.domain.ai.dto.response.RetrospectiveAiResponse;
import com.example.gifserverv2.domain.ai.dto.response.RetrospectiveStructureResponse;
import com.example.gifserverv2.domain.ai.service.RetrospectiveAiService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "활동 기록 AI 도움받기", description = "작성 중인 활동 기록을 AI로 다듬거나 구조를 추천받는다. 모든 AI 도움받기 API를 합쳐 사용자당 하루(KST) 20회까지 호출할 수 있고, 실패한 호출은 횟수에 포함되지 않는다. 성공한 결과는 서버가 사용자·기능별로 가장 최근 1건을 그날(KST)까지 보관한다. 같은 사용자가 같은 입력(AI에 보내는 제목·카테고리·본문이 같음. 제목·본문의 앞뒤 공백은 무시하고, 비어 있는 제목과 생략한 제목은 같게 본다)으로 다시 요청하면 AI를 호출하지 않고 보관된 결과를 cached=true로 돌려주며 횟수를 차감하지 않는다. regenerate=true면 보관된 결과를 무시하고 새로 생성해 횟수를 차감하고 보관 결과를 교체한다(실패하면 이전 결과는 그대로 남는다). 보관된 결과는 날짜가 바뀌면 만료되고, 서버 재시작 시 사라지며 서버 인스턴스마다 따로 보관된다. 결과를 본문에 적용할지는 프론트에서 정한다.")
@RestController
@RequestMapping("/api/ai/retrospective")
@RequiredArgsConstructor
public class RetrospectiveAiController {

    private final RetrospectiveAiService retrospectiveAiService;

    @Operation(summary = "문장 다듬기", description = "맞춤법·띄어쓰기·어색한 문장만 고치고 내용과 마크다운 구조는 유지한 본문을 반환한다. 본문이 20자 이상이어야 한다. 같은 입력의 오늘 결과가 보관돼 있으면 횟수 차감 없이 그 결과를 cached=true로 돌려준다(regenerate=true면 새로 생성).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "성공. 보관된 결과를 돌려주면 cached=true(횟수 차감 없음, 오늘 횟수를 다 썼어도 200), 새로 생성하면 cached=false"),
            @ApiResponse(responseCode = "400", description = "카테고리 누락, 본문 20자 미만·5000자 초과, 결과가 잘림(본문을 나눠서 시도)"),
            @ApiResponse(responseCode = "429", description = "오늘 사용 횟수(20회) 초과. 보관된 결과가 없거나 regenerate=true일 때만 난다"),
            @ApiResponse(responseCode = "502", description = "AI 응답 실패. 잠시 후 다시 시도"),
            @ApiResponse(responseCode = "503", description = "서버에 AI 기능이 설정되지 않음. 보관된 결과가 없거나 regenerate=true일 때만 난다")
    })
    @PostMapping("/polish")
    public ResponseEntity<RetrospectiveAiResponse> polish(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RetrospectiveAiRequest request
    ) {
        return ResponseEntity.ok(retrospectiveAiService.polish(user.userId(), request));
    }

    @Operation(summary = "목차 추천", description = "카테고리에 맞는 목차 4~6개와 그 목차대로 정리한 마크다운 초안을 반환한다. 본문이 비어 있으면 목차와 작성 안내만 담은 템플릿을 반환한다. 같은 입력의 오늘 결과가 보관돼 있으면 횟수 차감 없이 그 결과를 cached=true로 돌려준다(regenerate=true면 새로 생성).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "성공. 보관된 결과를 돌려주면 cached=true(횟수 차감 없음, 오늘 횟수를 다 썼어도 200), 새로 생성하면 cached=false"),
            @ApiResponse(responseCode = "400", description = "카테고리 누락, 본문 5000자 초과, 결과가 잘림"),
            @ApiResponse(responseCode = "429", description = "오늘 사용 횟수(20회) 초과. 보관된 결과가 없거나 regenerate=true일 때만 난다"),
            @ApiResponse(responseCode = "502", description = "AI 응답 실패. 잠시 후 다시 시도"),
            @ApiResponse(responseCode = "503", description = "서버에 AI 기능이 설정되지 않음. 보관된 결과가 없거나 regenerate=true일 때만 난다")
    })
    @PostMapping("/structure")
    public ResponseEntity<RetrospectiveStructureResponse> recommendStructure(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RetrospectiveAiRequest request
    ) {
        return ResponseEntity.ok(retrospectiveAiService.recommendStructure(user.userId(), request));
    }

    @Operation(summary = "포트폴리오용으로 변환", description = "본문을 `## 문제` / `## 해결` / `## 결과` 세 단락의 마크다운으로 바꿔 반환한다. 본문이 20자 이상이어야 한다. 같은 입력의 오늘 결과가 보관돼 있으면 횟수 차감 없이 그 결과를 cached=true로 돌려준다(regenerate=true면 새로 생성).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "성공. 보관된 결과를 돌려주면 cached=true(횟수 차감 없음, 오늘 횟수를 다 썼어도 200), 새로 생성하면 cached=false"),
            @ApiResponse(responseCode = "400", description = "카테고리 누락, 본문 20자 미만·5000자 초과, 결과가 잘림(본문을 나눠서 시도)"),
            @ApiResponse(responseCode = "429", description = "오늘 사용 횟수(20회) 초과. 보관된 결과가 없거나 regenerate=true일 때만 난다"),
            @ApiResponse(responseCode = "502", description = "AI 응답 실패. 잠시 후 다시 시도"),
            @ApiResponse(responseCode = "503", description = "서버에 AI 기능이 설정되지 않음. 보관된 결과가 없거나 regenerate=true일 때만 난다")
    })
    @PostMapping("/portfolio")
    public ResponseEntity<RetrospectiveAiResponse> toPortfolio(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RetrospectiveAiRequest request
    ) {
        return ResponseEntity.ok(retrospectiveAiService.toPortfolio(user.userId(), request));
    }
}
