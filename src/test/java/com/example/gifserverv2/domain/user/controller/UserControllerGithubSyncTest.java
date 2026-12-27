package com.example.gifserverv2.domain.user.controller;

import com.example.gifserverv2.domain.auth.dto.response.CurrentUserResponse;
import com.example.gifserverv2.domain.coin.exception.GithubException;
import com.example.gifserverv2.domain.coin.service.CoinSyncService;
import com.example.gifserverv2.domain.user.dto.response.GithubSyncResponse;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.service.UserService;
import com.example.gifserverv2.global.exception.GlobalExceptionHandler;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerGithubSyncTest {

    @Mock UserService userService;
    @Mock CoinSyncService coinSyncService;
    @InjectMocks UserController controller;

    private final AuthenticatedUser currentUser =
            new AuthenticatedUser(1L, "student@gsm.hs.kr", "홍길동", "2101", Role.USER, null, null, false, null);

    @Test
    void 동기화_응답은_사용자_정보와_이번에_얻은_코인을_펼쳐서_내려준다() throws Exception {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER);
        given(coinSyncService.syncCommitCoins(1L)).willReturn(30);
        given(userService.requireUser(1L)).willReturn(user);
        given(userService.buildCurrentUserResponse(user)).willReturn(currentUserResponse(230));

        GithubSyncResponse response = controller.syncGithubCoins(currentUser);
        JsonNode json = new ObjectMapper().valueToTree(response);

        assertThat(response.earnedCoin()).isEqualTo(30);
        assertThat(json.get("earnedCoin").asInt()).isEqualTo(30);
        assertThat(json.get("coinBalance").asInt()).isEqualTo(230);
        assertThat(json.get("id").asLong()).isEqualTo(1L);
        assertThat(json.get("githubUsername").asText()).isEqualTo("octocat");
        assertThat(json.has("user")).isFalse();
    }

    @Test
    void 새_커밋이_없으면_earnedCoin은_0이다() throws Exception {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER);
        given(coinSyncService.syncCommitCoins(1L)).willReturn(0);
        given(userService.requireUser(1L)).willReturn(user);
        given(userService.buildCurrentUserResponse(user)).willReturn(currentUserResponse(200));

        JsonNode json = new ObjectMapper().valueToTree(controller.syncGithubCoins(currentUser));

        assertThat(json.get("earnedCoin").asInt()).isZero();
        assertThat(json.get("coinBalance").asInt()).isEqualTo(200);
    }

    @Test
    void 동기화에_실패하면_502_본문에_에러_코드를_내려준다() throws Exception {
        assertErrorBody(GithubException.tokenExpired(null), "GITHUB_TOKEN_EXPIRED");
        assertErrorBody(GithubException.rateLimited(null), "GITHUB_RATE_LIMITED");
        assertErrorBody(GithubException.fetchFailed(null), "GITHUB_UNAVAILABLE");
        assertErrorBody(GithubException.connectionFailed(null), "GITHUB_UNAVAILABLE");
    }

    @Test
    void 에러_코드가_없는_예외의_본문에는_code가_없다() throws Exception {
        assertThat(syncFailure(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "실패")).has("code")).isFalse();
    }

    private void assertErrorBody(GithubException exception, String code) throws Exception {
        JsonNode body = syncFailure(exception);
        assertThat(body.get("code").asText()).isEqualTo(code);
        assertThat(body.get("status").asInt()).isEqualTo(502);
        assertThat(body.get("message").asText()).isEqualTo(exception.getReason());
    }

    private JsonNode syncFailure(Exception exception) throws Exception {
        willThrow(exception).given(coinSyncService).syncCommitCoins(1L);
        HandlerMethodArgumentResolver principal = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.getParameterType() == AuthenticatedUser.class;
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                          NativeWebRequest request, WebDataBinderFactory binderFactory) {
                return currentUser;
            }
        };
        byte[] body = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(principal)
                .build()
                .perform(post("/api/users/me/github/sync"))
                .andExpect(status().isBadGateway())
                .andReturn().getResponse().getContentAsByteArray();
        return new ObjectMapper().readTree(body);
    }

    private static CurrentUserResponse currentUserResponse(int coinBalance) {
        return new CurrentUserResponse(1L, "student@gsm.hs.kr", "홍길동", "2101", "2", "USER", "STUDENT",
                null, null, false, false, null, null, null, "octocat", null, coinBalance, true, true, null);
    }
}
