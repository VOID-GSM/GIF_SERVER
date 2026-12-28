package com.example.gifserverv2.domain.auth.controller;

import com.example.gifserverv2.domain.auth.dto.request.CreateTeacherCodeSessionRequest;
import com.example.gifserverv2.domain.auth.dto.request.OAuthSignInRequest;
import com.example.gifserverv2.domain.auth.dto.response.CreateAccessTokenResponse;
import com.example.gifserverv2.domain.auth.dto.response.OAuthSignInResponse;
import com.example.gifserverv2.domain.auth.service.AuthService;
import com.example.gifserverv2.domain.auth.service.DgOAuthFlowService;
import com.example.gifserverv2.domain.auth.service.GoogleOAuthFlowService;
import com.example.gifserverv2.domain.auth.service.TeacherCodeSignInService;
import com.example.gifserverv2.domain.auth.service.IssuedRefreshToken;
import com.example.gifserverv2.domain.auth.service.RefreshTokenService;
import com.example.gifserverv2.domain.auth.service.ReissueResult;
import com.example.gifserverv2.domain.auth.service.SignInResult;
import com.example.gifserverv2.global.security.RefreshTokenCookieFactory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@Tag(name = "인증", description = """
        DataGSM(학생·선생님) / Google(외부 사용자·지정된 관리자) OAuth 로그인.
        로그인 흐름: `/start`로 이동 → 각 OAuth 서버 로그인 → `redirectUri`로 `code`, `state`가 전달됨 →
        프론트가 그 값으로 `/callback`을 호출해 `accessToken`을 받는다.
        선생님은 DataGSM 대신 공통 인증번호와 이름으로도 로그인할 수 있다(`POST /teacher/code`, 리다이렉트 없이 바로 `accessToken`을 받는다).
        로그인 응답은 `Set-Cookie`로 refresh token(`gif_refresh_token`, HttpOnly, Path=`/api/auth`)도 내려준다.
        accessToken이 만료되면(401) `POST /api/auth/reissue`로 새 accessToken을 받는다. 쿠키를 주고받으려면 `withCredentials: true`로 호출한다.
        이 태그의 API는 모두 로그인 없이 호출한다.""")
@SecurityRequirements
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final DgOAuthFlowService dgOAuthFlowService;
    private final GoogleOAuthFlowService googleOAuthFlowService;
    private final TeacherCodeSignInService teacherCodeSignInService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookieFactory refreshTokenCookieFactory;

    @Operation(summary = "DataGSM 로그인 시작", description = """
            DataGSM 로그인 페이지로 302 리다이렉트한다. 브라우저에서 이 URL로 직접 이동해야 하며 fetch/axios로 호출하지 않는다.
            PKCE·state는 서버가 만들어 5분간 보관하므로 5분 안에 callback까지 완료해야 한다. `returnTo`는 callback 응답에 그대로 돌려준다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "302", description = "DataGSM 로그인 페이지로 이동"),
            @ApiResponse(responseCode = "400", description = "허용되지 않은 redirectUri")
    })
    @GetMapping("/dg/start")
    public ResponseEntity<Void> startDgLogin(
            @Parameter(description = "로그인 후 code/state를 받을 프론트 주소. 서버에 등록된 주소만 허용", example = "https://gif.example.com/auth/callback")
            @RequestParam String redirectUri,
            @Parameter(description = "로그인 완료 후 돌아갈 프론트 내부 경로(선택). `/`로 시작하는 상대 경로만 허용하며, 그 외에는 null로 처리된다", example = "/project/1")
            @RequestParam(required = false) String returnTo) {
        URI location = dgOAuthFlowService.createLoginRedirect(redirectUri, returnTo);
        return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
    }

    @Operation(summary = "DataGSM 로그인 완료", description = """
            redirectUri로 전달받은 `code`, `state`로 로그인을 완료하고 `accessToken`을 발급한다.
            처음 로그인하면 계정이 생성된다. 선생님은 `role=ADMIN`, 학생은 `role=USER`가 된다. 추가 정보 입력 단계는 없다.
            학생은 약관에 동의하지 않았으면 `termsAgreed=false`다. 프론트는 약관 화면을 보여주고 `POST /api/auth/terms`로 동의를 기록한다.
            선생님은 역할이 없으면 로그인할 때 `adminRole=GENERAL_TEACHER`를 받는다(이미 정한 역할은 유지). 학생의 `clientRole`은 null이어도 된다.
            승인되지 않은 DataGSM 계정은 로그인할 수 없다. 3학년 학생은 외부 사용자(`role=EXTERNAL`)로 로그인되며, 처음이면 외부 프로필을 입력해야 한다(`profileCompleted=false`). `state`는 한 번만 사용할 수 있다.
            응답 `Set-Cookie`로 refresh token(`gif_refresh_token`, HttpOnly)이 내려간다. 프론트는 `withCredentials: true`로 받아야 저장된다.
            이 브라우저에 이전 refresh token 쿠키가 있으면 로그인 성공 뒤 그 토큰은 폐기된다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "로그인 성공. `Set-Cookie`로 refresh token 쿠키 발급"),
            @ApiResponse(responseCode = "400", description = "code/state 누락, 만료·재사용된 state, DataGSM 사용자 정보 오류, DataGSM이 400으로 거절한 인가 코드(`DATAGSM_AUTH_CODE_INVALID`)"),
            @ApiResponse(responseCode = "403", description = "승인되지 않은 계정, 로그인할 수 없는 계정 유형"),
            @ApiResponse(responseCode = "502", description = "DataGSM 오류 응답, 서버의 DataGSM 클라이언트 설정 오류(`DATAGSM_BAD_GATEWAY`)"),
            @ApiResponse(responseCode = "503", description = "DataGSM 요청 한도 초과·연결 실패(`DATAGSM_UNAVAILABLE`)")
    })
    @GetMapping("/dg/callback")
    public ResponseEntity<OAuthSignInResponse> dgCallback(
            @Parameter(description = "DataGSM이 전달한 인가 코드") @RequestParam String code,
            @Parameter(description = "DataGSM이 전달한 state") @RequestParam String state,
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String previousRefreshToken) {
        return signedIn(dgOAuthFlowService.completeLogin(code, state, previousRefreshToken));
    }

    @Operation(summary = "Google 로그인 시작 (외부 사용자·관리자)", description = """
            Google 로그인 페이지로 302 리다이렉트한다. 브라우저에서 이 URL로 직접 이동해야 한다.
            Google 로그인은 교외 방문자(`role=EXTERNAL`)와 서버에 지정된 관리자(`role=ADMIN`, `adminRole=VOID`)용이다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "302", description = "Google 로그인 페이지로 이동"),
            @ApiResponse(responseCode = "400", description = "허용되지 않은 redirectUri")
    })
    @GetMapping("/google/start")
    public ResponseEntity<Void> startGoogleLogin(
            @Parameter(description = "로그인 후 code/state를 받을 프론트 주소. 서버에 등록된 주소만 허용", example = "https://gif.example.com/auth/google/callback")
            @RequestParam String redirectUri,
            @Parameter(description = "로그인 완료 후 돌아갈 프론트 내부 경로(선택)", example = "/project/1")
            @RequestParam(required = false) String returnTo) {
        URI location = googleOAuthFlowService.createLoginRedirect(redirectUri, returnTo);
        return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
    }

    @Operation(summary = "Google 로그인 완료 (외부 사용자·관리자)", description = """
            redirectUri로 전달받은 `code`, `state`로 로그인을 완료하고 `accessToken`을 발급한다.
            처음 로그인하면 외부 사용자(`role=EXTERNAL`) 계정이 생성된다.
            서버에 지정된 관리자 이메일(`APP_VOID_EMAILS`)이면 `role=ADMIN`, `adminRole=VOID`로 로그인되며 관리자 페이지로 이동시키면 된다.
            같은 이메일의 교내 계정이 이미 있으면 거부되며, DataGSM 로그인을 이용해야 한다.
            응답 `Set-Cookie`로 refresh token(`gif_refresh_token`, HttpOnly)이 내려간다. 프론트는 `withCredentials: true`로 받아야 저장된다.
            이 브라우저에 이전 refresh token 쿠키가 있으면 로그인 성공 뒤 그 토큰은 폐기된다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "로그인 성공. `Set-Cookie`로 refresh token 쿠키 발급"),
            @ApiResponse(responseCode = "400", description = "code/state 누락, 만료·재사용된 state, 이메일 정보 없음"),
            @ApiResponse(responseCode = "403", description = "교내 계정의 Google 로그인 시도, Google에서 인증되지 않은 이메일(`GOOGLE_EMAIL_NOT_VERIFIED`)"),
            @ApiResponse(responseCode = "502", description = "Google 토큰 교환·사용자 정보 조회 실패")
    })
    @GetMapping("/google/callback")
    public ResponseEntity<OAuthSignInResponse> googleCallback(
            @Parameter(description = "Google이 전달한 인가 코드") @RequestParam String code,
            @Parameter(description = "Google이 전달한 state") @RequestParam String state,
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String previousRefreshToken) {
        return signedIn(googleOAuthFlowService.completeLogin(code, state, previousRefreshToken));
    }

    @Operation(summary = "DataGSM 로그인 (PKCE 직접 처리)", description = """
            프론트가 PKCE를 직접 처리하는 경우에 쓴다. DataGSM에서 받은 인가 코드와 code_verifier로 로그인한다.
            일반적으로는 `/dg/start` → `/dg/callback` 흐름을 사용한다. 계정 생성·로그인 제한 규칙은 `/dg/callback`과 같다.
            응답 `Set-Cookie`로 refresh token(`gif_refresh_token`, HttpOnly)이 내려간다. 프론트는 `withCredentials: true`로 받아야 저장된다.
            이 브라우저에 이전 refresh token 쿠키가 있으면 로그인 성공 뒤 그 토큰은 폐기된다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "로그인 성공. `Set-Cookie`로 refresh token 쿠키 발급"),
            @ApiResponse(responseCode = "400", description = "필수 값 누락, 허용되지 않은 redirectUri, DataGSM 사용자 정보 오류, DataGSM이 400으로 거절한 인가 코드(`DATAGSM_AUTH_CODE_INVALID`)"),
            @ApiResponse(responseCode = "403", description = "승인되지 않은 계정, 로그인할 수 없는 계정 유형"),
            @ApiResponse(responseCode = "502", description = "DataGSM 오류 응답, 서버의 DataGSM 클라이언트 설정 오류(`DATAGSM_BAD_GATEWAY`)"),
            @ApiResponse(responseCode = "503", description = "DataGSM 요청 한도 초과·연결 실패(`DATAGSM_UNAVAILABLE`)")
    })
    @PostMapping("/signin")
    public ResponseEntity<OAuthSignInResponse> signIn(
            @Valid @RequestBody OAuthSignInRequest request,
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String previousRefreshToken) {
        return signedIn(authService.signIn(request, previousRefreshToken));
    }

    @Operation(summary = "선생님 인증번호 로그인", description = """
            모든 선생님이 같은 인증번호(서버 설정)와 이름으로 로그인한다. 리다이렉트 없이 바로 `accessToken`을 받는다. 로그인 없이 호출하며, 토큰을 붙여 보내도 무시한다.
            같은 이름의 선생님 계정이 있으면 그 계정으로 로그인하고(저장된 이름·역할은 바꾸지 않는다), 없으면 새 선생님 계정(`role=ADMIN`, `adminRole=GENERAL_TEACHER`)을 만든다.
            역할이 없던 기존 선생님 계정도 이 로그인에서 `adminRole=GENERAL_TEACHER`를 받는다. **추가 정보 입력 단계는 없으므로** 로그인 직후 바로 서비스 화면으로 보내면 된다.
            새 계정의 `email`은 `teacher-code-...@teacher.gif.local` 형식의 합성 이메일이다.
            이름은 앞뒤 공백을 지우고 연속 공백을 하나로 합쳐 비교한다(최대 50자). **인증번호로 새로 만든 계정은 이름을 바꿀 수 없으므로**
            정보 수정 화면의 이름 칸은 수정할 수 없게 해야 한다(`PATCH /api/users/me`로 다른 이름을 보내면 403 `TEACHER_CODE_NAME_FIXED`).
            인증번호로 만든 계정의 선생님이 나중에 DataGSM으로 처음 로그인하면, 같은 이름의 인증번호 계정이 하나뿐일 때 그 계정을 이어 쓴다.
            같은 이름의 관리자(`MASTER`·`VOID`) 계정이 있으면 거부되며 DataGSM·Google 로그인을 써야 한다. 같은 이름의 선생님 계정이 여러 개면 409이며 DataGSM 로그인을 써야 한다.
            시도 제한: 10분 동안 같은 IP·같은 이름으로 10회, 같은 IP 전체로 100회를 넘으면 첫 시도부터 10분이 지날 때까지 429(맞는 인증번호여도 거부). 성공한 시도는 세지 않는다.
            인증번호가 틀리면 401이 아니라 400을 돌려준다. 실패 응답 본문의 `code`로 이유를 구분한다.
            응답 `Set-Cookie`로 refresh token(`gif_refresh_token`, HttpOnly)이 내려간다. 프론트는 `withCredentials: true`로 받아야 저장된다.
            이 브라우저에 이전 refresh token 쿠키가 있으면 로그인 성공 뒤 그 토큰은 폐기된다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "로그인 성공. `returnTo`는 항상 null"),
            @ApiResponse(responseCode = "400", description = "인증번호·이름 누락 또는 길이 초과, 인증번호 불일치(`TEACHER_CODE_INVALID`), 공백만 있는 이름(`TEACHER_NAME_INVALID`)"),
            @ApiResponse(responseCode = "403", description = "인증번호 로그인이 꺼져 있음(`TEACHER_CODE_LOGIN_DISABLED`), 같은 이름의 관리자 계정(`TEACHER_CODE_ADMIN_ACCOUNT`), 인증번호 로그인을 쓸 수 없는 계정(`TEACHER_CODE_ACCOUNT_NOT_ALLOWED`)"),
            @ApiResponse(responseCode = "409", description = "같은 이름의 선생님 계정이 여러 개(`TEACHER_NAME_DUPLICATED`), 같은 이름으로 동시에 첫 로그인(`TEACHER_CODE_ACCOUNT_CONFLICT`)"),
            @ApiResponse(responseCode = "429", description = "인증번호 시도 횟수 초과(10분에 IP·이름당 10회 또는 IP당 100회, `TEACHER_CODE_TOO_MANY_ATTEMPTS`)")
    })
    @PostMapping("/teacher/code")
    public ResponseEntity<OAuthSignInResponse> signInWithTeacherCode(
            @Valid @RequestBody CreateTeacherCodeSessionRequest request,
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String previousRefreshToken,
            HttpServletRequest httpRequest) {
        return signedIn(teacherCodeSignInService.signIn(
                request.code(), request.name(), httpRequest.getRemoteAddr(), previousRefreshToken));
    }

    @Operation(summary = "accessToken 재발급", description = """
            refresh token 쿠키(`gif_refresh_token`)로 새 `accessToken`을 발급한다. accessToken 없이(만료된 상태에서) 호출한다.
            `withCredentials: true`로 호출해야 쿠키가 실린다. 요청 본문은 없다.
            호출할 때마다 refresh token을 새 값으로 바꾸고(rotation) 응답 `Set-Cookie`로 내려준다. refresh token 만료 시각은 로그인 시점 기준으로 고정이며 재발급해도 늘어나지 않는다.
            새 accessToken은 DB의 최신 사용자 정보로 만든다.
            이미 사용한(교체된) refresh token을 다시 보내면 탈취로 보고 그 사용자의 모든 기기에서 로그아웃시킨다. 여러 탭이 같은 쿠키로 동시에 호출해도 이 경우에 해당하므로, 프론트는 재발급 요청을 하나로 묶어야 한다.
            단, 서버에 유예 시간(`jwt.refresh-reuse-grace-seconds`)이 설정돼 있으면 처음 교체된 지 그 시간이 지나지 않은 토큰은 재사용으로 보지 않고 받아 준다(유예 안이면 여러 번 내도 된다). 이때도 새 refresh token을 `Set-Cookie`로 내려주므로, 응답을 받지 못해 이전 쿠키로 다시 호출한 브라우저도 최신 쿠키로 돌아온다.
            이 API의 401은 다시 로그인해야 한다는 뜻이다. 재시도하지 말고 로그인 페이지로 보낸다. 401 본문의 `code`로 이유를 구분한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "재발급 성공. `Set-Cookie`로 새 refresh token"),
            @ApiResponse(responseCode = "401", description = """
                    `REFRESH_TOKEN_MISSING`(쿠키 없음), `REFRESH_TOKEN_INVALID`(위조·로그아웃된 토큰), `REFRESH_TOKEN_EXPIRED`(만료),
                    `REFRESH_TOKEN_REUSED`(이미 사용된 토큰. 모든 기기 로그아웃됨), `USER_NOT_FOUND`(사용자 없음)"""),
            @ApiResponse(responseCode = "503", description = "요청이 몰려 처리하지 못함. 잠시 후 다시 시도")
    })
    @PostMapping("/reissue")
    public ResponseEntity<CreateAccessTokenResponse> reissue(
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String refreshToken) {
        ReissueResult result = refreshTokenService.reissue(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()))
                .body(result.response());
    }

    @Operation(summary = "로그아웃", description = """
            이 브라우저의 refresh token을 폐기하고 쿠키를 지운다. 다른 기기의 로그인은 유지된다.
            accessToken이 만료된 상태에서도 호출할 수 있다. 쿠키가 없거나 이미 폐기된 토큰이어도 204를 돌려준다(여러 번 호출해도 같다).
            이미 발급된 accessToken은 만료 전까지 유효하므로 프론트가 저장한 accessToken은 직접 지운다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "로그아웃 완료. `Set-Cookie`로 refresh token 쿠키 삭제"),
            @ApiResponse(responseCode = "503", description = "요청이 몰려 처리하지 못함. 잠시 후 다시 시도")
    })
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @Parameter(hidden = true) @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String refreshToken) {
        refreshTokenService.revoke(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookieFactory.expire().toString())
                .build();
    }

    private ResponseEntity<OAuthSignInResponse> signedIn(SignInResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()))
                .body(result.response());
    }

    private String refreshCookie(IssuedRefreshToken refreshToken) {
        return refreshTokenCookieFactory.create(refreshToken.value(), refreshToken.maxAgeSeconds()).toString();
    }
}
