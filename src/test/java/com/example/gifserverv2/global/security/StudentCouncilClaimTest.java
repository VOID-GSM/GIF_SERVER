package com.example.gifserverv2.global.security;

import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

class StudentCouncilClaimTest {

    private static final String SECRET = "test-secret-key-for-student-council-claim-0123456789";

    private final JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(SECRET, 60);
    private final TokenAuthenticationFilter filter = new TokenAuthenticationFilter(jwtTokenProvider);

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 학생회_사용자의_토큰은_principal의_studentCouncil이_true다() throws Exception {
        UserEntity user = new UserEntity("council@gsm.hs.kr", "회장", "2101", Role.USER);
        ReflectionTestUtils.setField(user, "id", 1L);
        user.updateStudentCouncil(true);

        assertThat(authenticate(jwtTokenProvider.createToken(user)).studentCouncil()).isTrue();
    }

    @Test
    void 일반_학생의_토큰은_studentCouncil이_false다() throws Exception {
        UserEntity user = new UserEntity("student@gsm.hs.kr", "학생", "1101", Role.USER);
        ReflectionTestUtils.setField(user, "id", 2L);

        assertThat(authenticate(jwtTokenProvider.createToken(user)).studentCouncil()).isFalse();
    }

    @Test
    void 배포_전에_발급된_claim_없는_토큰은_studentCouncil이_false다() throws Exception {
        String legacyToken = Jwts.builder()
                .subject("3")
                .claim("email", "student@gsm.hs.kr")
                .claim("name", "학생")
                .claim("role", "USER")
                .claim("gradeHead", false)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        AuthenticatedUser principal = authenticate(legacyToken);

        assertThat(principal.role()).isEqualTo(Role.USER);
        assertThat(principal.studentCouncil()).isFalse();
    }

    private AuthenticatedUser authenticate(String token) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return (AuthenticatedUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}
