package com.example.gifserverv2.domain.auth.controller;

import com.example.gifserverv2.domain.auth.dto.request.CreateTermsAgreementRequest;
import com.example.gifserverv2.domain.auth.dto.response.CreateTermsAgreementResponse;
import com.example.gifserverv2.domain.user.service.TermsAgreementService;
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

@Tag(name = "약관 동의", description = """
        DataGSM으로 로그인한 재학생(`role=USER`)의 서비스 이용약관·개인정보 처리방침 동의.
        로그인 응답과 `GET /api/users/me`의 `termsAgreed`가 false면 약관 화면을 보여주고 이 API로 동의를 기록한다.""")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class TermsAgreementController {

    private final TermsAgreementService termsAgreementService;

    @Operation(summary = "재학생 약관 동의", description = """
            재학생(`role=USER`)만 호출할 수 있다. 선생님·외부 사용자는 403이다. 외부 사용자는 `POST /api/auth/external/profile`에서 동의한다.

            - `agreedTerms`는 true여야 한다.
            - 처음 동의한 시각을 저장한다. 이미 동의했으면 다시 저장하지 않고 처음 동의한 시각을 그대로 돌려준다(중복 클릭에도 200).
            - 토큰은 재발급하지 않는다. `termsAgreed`는 매번 서버에서 계산한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "동의 기록 성공 또는 이미 동의함"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류, 약관 미동의(`agreedTerms`가 true가 아님)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않았거나 사용자를 찾을 수 없음(`USER_NOT_FOUND`)"),
            @ApiResponse(responseCode = "403", description = "재학생이 아님(`ACCESS_DENIED`, `EXTERNAL_USER_FORBIDDEN`, `TERMS_NOT_REQUIRED`)")
    })
    @PostMapping("/terms")
    public ResponseEntity<CreateTermsAgreementResponse> agree(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateTermsAgreementRequest request) {
        return ResponseEntity.ok(termsAgreementService.agree(user));
    }
}
