package com.example.gifserverv2.global.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] SCHOOL_ROLES = {"USER", "ADMIN"};

    private final TokenAuthenticationFilter tokenAuthenticationFilter;
    private final List<String> allowedOrigins;

    public SecurityConfig(
            TokenAuthenticationFilter tokenAuthenticationFilter,
            @Value("${app.cors.allowed-origins:http://localhost:3000}") String allowedOrigins) {
        this.tokenAuthenticationFilter = tokenAuthenticationFilter;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .collect(Collectors.toList());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler(new JsonAccessDeniedHandler()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/dg/start", "/api/auth/dg/callback").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/google/start", "/api/auth/google/callback").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signin").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/teacher/code").permitAll()
                        // accessToken이 만료된 상태에서 호출한다. refresh token 쿠키로만 판단한다.
                        .requestMatchers(HttpMethod.POST, "/api/auth/reissue", "/api/auth/logout").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/files/**").permitAll()

                        // 비로그인 방문자도 조회수를 올릴 수 있다.
                        // 아래 POST 인증 규칙보다 반드시 먼저 와야 한다.
                        .requestMatchers(HttpMethod.POST, "/api/project/*/view").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/project/filter").permitAll()
                        // 프로젝트 검색도 목록과 같이 비로그인을 허용한다. 아래 GET /api/project/* 규칙보다 먼저 와야 한다 (#413)
                        .requestMatchers(HttpMethod.GET, "/api/project/search").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/project/{projectId:\\d+}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/project/{projectId:\\d+}/comments").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/project/{projectId:\\d+}/links").permitAll()
                        // 공개 목록·상세에서 AI 요약을 보여준다. 저장된 요약을 재사용하고, 동시 첫 요청·실패 재시도는 AiSummaryService 가 막는다 (#416)
                        .requestMatchers(HttpMethod.GET, "/api/project/{projectId:\\d+}/summary").permitAll()

                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/external/profile").hasRole("EXTERNAL")
                        .requestMatchers(HttpMethod.POST, "/api/auth/terms").hasRole("USER")

                        // 외부 사용자(EXTERNAL)는 아래 조회·참여 API만 사용할 수 있다.
                        .requestMatchers(HttpMethod.GET, "/api/project/me", "/api/project/admin").hasAnyRole(SCHOOL_ROLES)
                        .requestMatchers(HttpMethod.GET, "/api/project/*", "/api/project/*/links",
                                "/api/project/*/engagement", "/api/project/*/comments").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/project/*/comments", "/api/project/*/like").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/project/*/comments/*", "/api/project/*/like").authenticated()

                        .requestMatchers(HttpMethod.GET, "/api/users/me").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/users/me").authenticated()

                        // 마이페이지. GitHub 연동(/api/users/me/github/**)은 재학생 전용이라 열지 않는다.
                        .requestMatchers("/api/users/me/mypage", "/api/users/me/profile-image",
                                "/api/users/me/links", "/api/users/me/links/*", "/api/users/me/items").authenticated()
                        // 마이페이지 역량검사 기록 (#246). 역량검사처럼 외부 사용자도 쓴다
                        .requestMatchers(HttpMethod.GET, "/api/users/me/assessments").authenticated()

                        // 마이페이지 내가 쓴 댓글·좋아요한 프로젝트
                        .requestMatchers(HttpMethod.GET, "/api/users/me/comments", "/api/users/me/likes").authenticated()
                        // 마이페이지 활동 기록 댓글·좋아요한 댓글·좋아요한 기록. 활동 기록 API처럼 외부 사용자에게는 열지 않는다 (#531, #532, #533)
                        .requestMatchers(HttpMethod.GET, "/api/users/me/retrospective-comments",
                                "/api/users/me/retrospective-comment-likes", "/api/users/me/retrospective-likes").hasAnyRole(SCHOOL_ROLES)

                        // 다른 사용자의 공개 프로필
                        .requestMatchers(HttpMethod.GET, "/api/users/{userId:\\d+}/profile").authenticated()
                        // 다른 사용자의 장착 띤은 프로필과 같이 외부 사용자에게도 연다. 활동 기록은 기존 활동 기록 API처럼 재학생·선생님만 (#427)
                        .requestMatchers(HttpMethod.GET, "/api/users/{userId:\\d+}/items/equipped").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/users/{userId:\\d+}/retrospectives").hasAnyRole(SCHOOL_ROLES)

                        // Thyn 꾸미기(아이템)
                        .requestMatchers("/api/items/**").authenticated()

                        // 역량검사: 일반 사용자(USER)와 외부 사용자(EXTERNAL)만 접근 가능
                        .requestMatchers("/api/assessment/**").hasAnyRole("USER", "EXTERNAL")

                        // 인기상·워스트상 투표: 후보·내 투표·투표 저장·공개된 수상팀만 외부 사용자에게 연다. 설정·결과는 anyRequest + @PreAuthorize.
                        // 선생님(ADMIN)도 투표하므로 hasAnyRole("USER", "EXTERNAL")로 쓰지 않는다. VOID 등은 서비스에서 거른다.
                        .requestMatchers(HttpMethod.GET, "/api/award/candidates", "/api/award/vote", "/api/award/winner").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/award/vote").authenticated()

                        .requestMatchers("/api/notifications/**", "/api/push/**").authenticated()
                        .anyRequest().hasAnyRole(SCHOOL_ROLES))
                .addFilterBefore(tokenAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}