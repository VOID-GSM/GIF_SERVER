package com.example.gifserverv2.domain.auth.controller;

import com.example.gifserverv2.domain.auth.dto.request.CreateExternalProfileRequest;
import com.example.gifserverv2.domain.auth.dto.response.CreateExternalProfileResponse;
import com.example.gifserverv2.domain.user.service.ExternalProfileService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "외부 사용자 프로필", description = """
        Google로 로그인한 외부 사용자(`role=EXTERNAL`)의 이름·휴대전화번호 입력.
        로그인 응답과 `GET /api/users/me`의 `profileCompleted`가 false면 이 API로 입력받는다.""")
@RestController
@RequestMapping("/api/auth/external")
@RequiredArgsConstructor
public class ExternalProfileController {

    private final ExternalProfileService externalProfileService;

    @Operation(summary = "외부 사용자 이름·휴대전화번호 입력", description = """
            외부 사용자(`role=EXTERNAL`)만 호출할 수 있다. 학생·선생님·Google 관리자는 403이다.
            계정당 한 번만 입력할 수 있고 수정할 수 없다. 다시 호출하면 409 `PROFILE_ALREADY_COMPLETED`.

            - `name`: 앞뒤 공백을 제거해 저장한다. 20자 이하.
            - `phone`: 숫자 이외 문자(하이픈·공백·괄호 등)를 모두 제거하고, 국가번호 `+82`(한국)·`+81`(일본)는 앞자리 `0`으로 바꾼 뒤 한국 `01[016789]` 10~11자리 또는 일본 `070`·`080`·`090` 11자리인지 확인한다. 그 외 국가·유선 번호는 받지 않는다. SMS 인증은 하지 않는다.
            - 같은 휴대전화번호는 한 계정에서만 쓸 수 있다(409 `PHONE_ALREADY_REGISTERED`, 어느 계정인지는 알려주지 않는다).
            - `agreedTerms`(약관 동의)와 `over14`(만 14세 이상)는 모두 true여야 한다.
            - 전화번호는 암호화해 저장하고 응답에는 마스킹한 번호만 돌려준다.
            - 입력한 이름·전화번호는 2027-01-08 23:59(KST)에 파기한다. 그 이후 호출은 409 `PROFILE_COLLECTION_CLOSED`.
            - 토큰은 재발급하지 않는다. `profileCompleted`는 매번 서버에서 계산한다.

            오류 응답 본문의 `code`로 원인을 구분한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "입력 성공"),
            @ApiResponse(responseCode = "400", description = "본문 형식 오류, 이름·휴대전화번호 누락·길이 초과, 약관 미동의, 만 14세 미만, 정규화 후 이름이 빔(`INVALID_NAME`), 휴대전화번호 형식 오류(`INVALID_PHONE`)"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않았거나 사용자를 찾을 수 없음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자가 아님(`ACCESS_DENIED`, `NOT_EXTERNAL_USER`)"),
            @ApiResponse(responseCode = "409", description = "이미 입력함(`PROFILE_ALREADY_COMPLETED`), 다른 계정에서 사용한 휴대전화번호(`PHONE_ALREADY_REGISTERED`), 수집 기간 종료(`PROFILE_COLLECTION_CLOSED`)"),
            @ApiResponse(responseCode = "503", description = "서버 설정 문제로 지금은 저장할 수 없음(`EXTERNAL_PROFILE_UNAVAILABLE`)")
    })
    @PostMapping("/profile")
    public ResponseEntity<CreateExternalProfileResponse> createProfile(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateExternalProfileRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(externalProfileService.create(user, request));
    }
}
