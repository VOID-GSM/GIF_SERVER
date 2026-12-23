package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.auth.dto.response.GithubUserInfo;
import com.example.gifserverv2.domain.auth.service.GithubOAuthClient;
import com.example.gifserverv2.domain.coin.exception.CoinException;
import com.example.gifserverv2.domain.coin.service.CoinAccountOpener;
import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.coin.service.CoinSyncService;
import com.example.gifserverv2.domain.coin.service.GithubFetchService;
import com.example.gifserverv2.domain.coin.service.GithubFetchService.PushedCommit;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({UserService.class, CoinSyncService.class, CoinService.class, CoinAccountOpener.class,
        ExternalProfileService.class, PhoneNumberCipher.class})
class GithubReconnectTest {

    @Autowired UserService userService;
    @Autowired CoinSyncService coinSyncService;
    @Autowired UserRepository userRepository;
    @Autowired EntityManager em;
    @MockitoBean GithubOAuthClient githubOAuthClient;
    @MockitoBean GithubFetchService githubFetchService;
    @MockitoBean JwtTokenProvider jwtTokenProvider;

    private final Instant connectedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);
    private final Map<String, Instant> pushed = new LinkedHashMap<>();
    private Long userId;

    @BeforeEach
    void setUp() {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "홍길동", "2101", Role.USER);
        user.connectGithub("octocat", "avatar", "old-token", connectedAt);
        userId = userRepository.save(user).getId();

        // 푸시한 커밋을 "아이디/SHA" 로 두고, since 이후의 그 아이디 커밋만 돌려준다
        given(githubFetchService.fetchPushedCommits(anyString(), any(), any())).willAnswer(call -> {
            String prefix = call.<String>getArgument(0).toLowerCase() + "/";
            Instant since = call.getArgument(2);
            return pushed.entrySet().stream()
                    .filter(e -> e.getKey().startsWith(prefix) && !e.getValue().isBefore(since))
                    .map(e -> new PushedCommit(e.getKey(), "fp-" + e.getKey())).toList();
        });
    }

    @Test
    void 같은_계정으로_해제_후_재연동하면_해제_전_미동기화_커밋을_지급하고_이미_지급한_커밋은_다시_지급하지_않는다() {
        pushed.put("octocat/a", daysAgo(5));
        assertThat(sync(userId)).isEqualTo(10);
        pushed.put("octocat/b", Instant.now());

        disconnect(userId);
        connect(userId, "octocat", "new-token");

        assertThat(sync(userId)).isEqualTo(10);
        assertThat(sync(userId)).isZero();
        assertThat(user(userId).getGithubAccessToken()).isEqualTo("new-token");
    }

    @Test
    void 한_번도_동기화하지_않았어도_재연동_전_커밋을_지급한다() {
        pushed.put("octocat/a", daysAgo(5));

        disconnect(userId);
        disconnect(userId);
        connect(userId, "OctoCat", "new-token");

        assertThat(sync(userId)).isEqualTo(10);
    }

    @Test
    void 해제하지_않고_같은_계정으로_다시_연동하면_토큰만_바뀐다() {
        connect(userId, "octocat", "new-token");

        assertThat(user(userId).getGithubAccessToken()).isEqualTo("new-token");
        assertThat(user(userId).getGithubConnectedAt()).isEqualTo(connectedAt);
    }

    @Test
    void 해제하면_연동_정보는_지워지고_동기화할_수_없다() {
        disconnect(userId);

        assertThat(user(userId).getGithubUsername()).isNull();
        assertThat(user(userId).getGithubAccessToken()).isNull();
        assertThat(user(userId).getGithubAvatarUrl()).isNull();
        assertThatThrownBy(() -> sync(userId))
                .isInstanceOfSatisfying(CoinException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void 다른_계정으로_재연동하면_이전_커밋을_지급하지_않는다() {
        pushed.put("octocat/a", daysAgo(5));
        pushed.put("other/b", daysAgo(5));

        disconnect(userId);
        connect(userId, "other", "token");

        assertThat(sync(userId)).isZero();
    }

    @Test
    void 해제하지_않고_다른_계정으로_바꿔도_이전_커밋을_지급하지_않는다() {
        pushed.put("octocat/a", daysAgo(5));
        pushed.put("other/b", daysAgo(5));

        connect(userId, "other", "token");

        assertThat(sync(userId)).isZero();
    }

    @Test
    void 다른_계정을_거쳐_원래_계정으로_돌아오면_새로_집계한다() {
        pushed.put("octocat/a", daysAgo(5));

        disconnect(userId);
        connect(userId, "other", "token");
        disconnect(userId);
        connect(userId, "octocat", "token");

        assertThat(sync(userId)).isZero();
    }

    @Test
    void 다른_사용자가_그사이_같은_GitHub_계정을_연동했으면_이어서_집계하지_않는다() {
        Long otherId = userRepository.save(new UserEntity("other@gsm.hs.kr", "김철수", "2102", Role.USER)).getId();
        disconnect(userId);
        connect(otherId, "OctoCat", "token");
        pushed.put("octocat/a", Instant.now());
        assertThat(sync(otherId)).isEqualTo(10);

        disconnect(otherId);
        connect(userId, "octocat", "token");

        assertThat(sync(userId)).isZero();
        assertThat(user(otherId).getGithubConnectedAt()).isNull();
    }

    @Test
    void 이미_다른_사용자가_쓰는_GitHub_계정이면_409이고_기존_기록을_지우지_않는다() {
        UserEntity other = new UserEntity("other@gsm.hs.kr", "김철수", "2102", Role.USER);
        other.connectGithub("taken", null, "token", connectedAt);
        userRepository.save(other);
        disconnect(userId);

        assertThatThrownBy(() -> connect(userId, "taken", "token"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        em.clear();
        connect(userId, "octocat", "token");

        assertThat(user(userId).getGithubConnectedAt()).isEqualTo(connectedAt);
    }

    @Test
    void 다른_GitHub_계정을_연동하는_사용자는_남의_기록을_지우지_않는다() {
        Long otherId = userRepository.save(new UserEntity("other@gsm.hs.kr", "김철수", "2102", Role.USER)).getId();
        disconnect(userId);
        connect(otherId, "other", "token");
        connect(userId, "octocat", "token");

        assertThat(user(userId).getGithubConnectedAt()).isEqualTo(connectedAt);
    }

    private static Instant daysAgo(int days) {
        return Instant.now().minus(Duration.ofDays(days));
    }

    private void connect(Long id, String login, String token) {
        given(githubOAuthClient.getAccessToken("code")).willReturn(token);
        given(githubOAuthClient.getUserInfo(token)).willReturn(new GithubUserInfo(login, 1L, null, null));
        userService.connectGithub(auth(id), "code");
        flushAndClear();
    }

    private void disconnect(Long id) {
        userService.disconnectGithub(auth(id));
        flushAndClear();
    }

    private int sync(Long id) {
        int earned = coinSyncService.syncCommitCoins(id);
        flushAndClear();
        return earned;
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    private UserEntity user(Long id) {
        return userRepository.findById(id).orElseThrow();
    }

    private static AuthenticatedUser auth(Long id) {
        return new AuthenticatedUser(id, "student@gsm.hs.kr", "홍길동", "2101", Role.USER, null, null, false, null);
    }
}
