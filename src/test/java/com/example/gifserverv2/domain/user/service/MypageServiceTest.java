package com.example.gifserverv2.domain.user.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.dto.request.UpdateMypageRequest;
import com.example.gifserverv2.domain.user.dto.request.UserLinkRequest;
import com.example.gifserverv2.domain.user.dto.response.MypageResponse;
import com.example.gifserverv2.domain.user.dto.response.UserLinkResponse;
import com.example.gifserverv2.domain.user.dto.response.UserProfileResponse;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserLinkRepository;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.file.FileStorageService;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({MypageService.class, PublicProfileGuard.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MypageServiceTest {

    private static final AuthenticatedUser STUDENT_VIEWER =
            new AuthenticatedUser(900L, "viewer@gsm.hs.kr", "조회자", "2101", Role.USER, null, null, false, null);
    private static final AuthenticatedUser EXTERNAL_VIEWER =
            new AuthenticatedUser(901L, "visitor2@gmail.com", "방문자", null, Role.EXTERNAL, null, null, false, null);

    @Autowired MypageService service;
    @Autowired UserRepository userRepository;
    @Autowired UserLinkRepository linkRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @MockitoBean FileStorageService fileStorageService;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("s1203@gsm.hs.kr", "김학생", "1203", Role.USER, "1")).getId();
    }

    @AfterEach
    void tearDown() {
        linkRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 기본_정보와_소속_팀을_조회한다() {
        Project member = projectRepository.save(Project.builder().name("VOID").teamName("보이드").build());
        Project leader = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        memberRepository.save(ProjectMember.builder().project(member).userId(userId).role(ClientRole.MEMBER).part("백엔드").build());
        memberRepository.save(ProjectMember.builder().project(leader).userId(userId).role(ClientRole.LEADER).part("프론트엔드").build());

        MypageResponse mypage = service.getMypage(userId);

        assertThat(mypage.name()).isEqualTo("김학생");
        assertThat(mypage.grade()).isEqualTo(1);
        assertThat(mypage.classNo()).isEqualTo(2);
        assertThat(mypage.profileImageUrl()).isNull();
        assertThat(mypage.customProfileImage()).isFalse();
        // 팀장인 팀이 먼저
        assertThat(mypage.teams())
                .extracting(MypageResponse.TeamInfo::teamName, MypageResponse.TeamInfo::role, MypageResponse.TeamInfo::part)
                .containsExactly(tuple("더모먼트", "LEADER", "프론트엔드"), tuple("보이드", "MEMBER", "백엔드"));
    }

    @Test
    void 외부_사용자는_학번_정보가_null이고_팀은_빈_배열이다() {
        Long externalId = userRepository.save(new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL)).getId();
        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        memberRepository.save(ProjectMember.builder().project(project).userId(externalId).role(ClientRole.MEMBER).part("디자인").build());

        MypageResponse mypage = service.updateMypage(externalId, new UpdateMypageRequest("디자인", List.of("Figma")));

        assertThat(mypage.name()).isEqualTo("방문객");
        assertThat(mypage.studentNumber()).isNull();
        assertThat(mypage.grade()).isNull();
        assertThat(mypage.classNo()).isNull();
        assertThat(mypage.teams()).isEmpty();
        assertThat(mypage.profileImageUrl()).isNull();
        assertThat(mypage.major()).isEqualTo("디자인");
        assertThat(mypage.techStacks()).containsExactly("Figma");
    }

    @Test
    void 다른_학생의_공개_프로필을_조회한다() {
        Project member = projectRepository.save(Project.builder().name("VOID").teamName("보이드").build());
        Project leader = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        memberRepository.save(ProjectMember.builder().project(member).userId(userId).role(ClientRole.MEMBER).part("백엔드").build());
        memberRepository.save(ProjectMember.builder().project(leader).userId(userId).role(ClientRole.LEADER).part("프론트엔드").build());
        service.updateMypage(userId, new UpdateMypageRequest("백엔드", List.of("Spring")));
        service.addLink(userId, new UserLinkRequest("블로그", "https://blog.example.com"));

        UserProfileResponse profile = service.getProfile(userId, STUDENT_VIEWER);

        assertThat(profile.name()).isEqualTo("김학생");
        assertThat(profile.accountType()).isEqualTo(AccountType.STUDENT);
        assertThat(profile.studentNumber()).isEqualTo("1203");
        assertThat(profile.grade()).isEqualTo(1);
        assertThat(profile.classNo()).isEqualTo(2);
        assertThat(profile.major()).isEqualTo("백엔드");
        assertThat(profile.techStacks()).containsExactly("Spring");
        assertThat(profile.teams()).extracting(MypageResponse.TeamInfo::teamName).containsExactly("더모먼트", "보이드");
        assertThat(profile.links()).extracting(UserLinkResponse::url).containsExactly("https://blog.example.com");
    }

    @Test
    void 팀_목록은_프로젝트를_함께_조회한다() {
        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());

        // 트랜잭션 밖에서 조회해도 프로젝트가 이미 로딩돼 있어야 멤버마다 추가 쿼리가 나가지 않는다
        List<ProjectMember> members = memberRepository.findAllByUserId(userId);

        assertThat(members).hasSize(1)
                .allSatisfy(member -> assertThat(Hibernate.isInitialized(member.getProject())).isTrue());
    }

    @Test
    void 외부_사용자의_프로필은_학교_정보_없이_조회한다() {
        UserEntity external = new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL);
        external.updateMajor("디자인");
        Long externalId = userRepository.save(external).getId();
        service.addLink(externalId, new UserLinkRequest(null, "https://portfolio.example.com"));

        UserProfileResponse profile = service.getProfile(externalId, STUDENT_VIEWER);

        assertThat(profile.accountType()).isEqualTo(AccountType.EXTERNAL);
        assertThat(profile.name()).isEqualTo("방문객");
        assertThat(profile.major()).isEqualTo("디자인");
        assertThat(profile.studentNumber()).isNull();
        assertThat(profile.grade()).isNull();
        assertThat(profile.classNo()).isNull();
        assertThat(profile.teams()).isEmpty();
        assertThat(profile.links()).extracting(UserLinkResponse::url).containsExactly("https://portfolio.example.com");
    }

    @Test
    void 외부_사용자가_학생_프로필을_보면_학번과_반은_숨기고_이름_학년_팀은_보인다() {
        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());

        UserProfileResponse profile = service.getProfile(userId, EXTERNAL_VIEWER);

        assertThat(profile.studentNumber()).isNull();
        assertThat(profile.classNo()).isNull();
        assertThat(profile.name()).isEqualTo("김학생");
        assertThat(profile.grade()).isEqualTo(1);
        assertThat(profile.teams()).extracting(MypageResponse.TeamInfo::teamName).containsExactly("더모먼트");
    }

    @Test
    void 선생님_계정이나_없는_사용자의_프로필은_404() {
        Long teacherId = userRepository.save(new UserEntity("teacher@gsm.hs.kr", "김선생", null, Role.ADMIN, null)).getId();

        assertStatus(HttpStatus.NOT_FOUND, () -> service.getProfile(teacherId, STUDENT_VIEWER));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.getProfile(teacherId + 1000, STUDENT_VIEWER));
    }

    @Test
    void 전공과_기술_스택을_수정한다() {
        MypageResponse updated = service.updateMypage(userId,
                new UpdateMypageRequest("  백엔드  ", List.of(" Spring ", "React", "spring", "MySQL")));

        assertThat(updated.major()).isEqualTo("백엔드");
        assertThat(updated.techStacks()).containsExactly("Spring", "React", "MySQL");
        assertThat(service.getMypage(userId).techStacks()).containsExactly("Spring", "React", "MySQL");
    }

    @Test
    void null_필드는_유지하고_빈_값은_삭제한다() {
        service.updateMypage(userId, new UpdateMypageRequest("백엔드", List.of("Spring")));

        MypageResponse kept = service.updateMypage(userId, new UpdateMypageRequest(null, null));
        assertThat(kept.major()).isEqualTo("백엔드");
        assertThat(kept.techStacks()).containsExactly("Spring");

        MypageResponse cleared = service.updateMypage(userId, new UpdateMypageRequest("", List.of()));
        assertThat(cleared.major()).isNull();
        assertThat(cleared.techStacks()).isEmpty();
    }

    @Test
    void 프로필_이미지를_올리면_기존_이미지를_지우고_삭제하면_GitHub_아바타로_돌아간다() {
        UserEntity user = userRepository.findById(userId).orElseThrow();
        user.connectGithub("octocat", "https://avatars/octocat", "token", Instant.now());
        userRepository.save(user);
        given(fileStorageService.save(any(), eq("users/profile")))
                .willReturn("https://files/users/profile/a.png", "https://files/users/profile/b.png");

        assertThat(service.getMypage(userId).profileImageUrl()).isEqualTo("https://avatars/octocat");

        service.updateProfileImage(userId, image("a.png"));
        MypageResponse replaced = service.updateProfileImage(userId, image("b.png"));
        assertThat(replaced.profileImageUrl()).isEqualTo("https://files/users/profile/b.png");
        assertThat(replaced.customProfileImage()).isTrue();
        verify(fileStorageService).delete("https://files/users/profile/a.png");

        MypageResponse deleted = service.deleteProfileImage(userId);
        assertThat(deleted.profileImageUrl()).isEqualTo("https://avatars/octocat");
        assertThat(deleted.customProfileImage()).isFalse();
        verify(fileStorageService).delete("https://files/users/profile/b.png");
    }

    @Test
    void 프로필_이미지를_동시에_올려도_DB에_남지_않은_파일은_삭제된다() throws Exception {
        // 두 요청이 파일 저장까지 마친 뒤 동시에 DB 반영 단계로 들어가게 한다.
        CyclicBarrier bothSaved = new CyclicBarrier(2);
        AtomicInteger sequence = new AtomicInteger();
        given(fileStorageService.save(any(), eq("users/profile"))).willAnswer(invocation -> {
            String url = "https://files/users/profile/" + sequence.incrementAndGet() + ".png";
            bothSaved.await(5, TimeUnit.SECONDS);
            return url;
        });

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<MypageResponse> first = executor.submit(() -> service.updateProfileImage(userId, image("a.png")));
            Future<MypageResponse> second = executor.submit(() -> service.updateProfileImage(userId, image("b.png")));
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        String saved = userRepository.findById(userId).orElseThrow().getProfileImageUrl();
        String orphan = saved.endsWith("/1.png") ? "https://files/users/profile/2.png" : "https://files/users/profile/1.png";
        verify(fileStorageService).delete(orphan);
        verify(fileStorageService, never()).delete(saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"evil.svg", "doc.pdf", "noext"})
    void 이미지가_아닌_파일은_저장하지_않고_400(String filename) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.updateProfileImage(userId, image(filename)));
        verify(fileStorageService, never()).save(any(), any());
    }

    @Test
    void 개인_링크를_추가_수정_삭제한다() {
        UserLinkResponse blog = service.addLink(userId, new UserLinkRequest(" 블로그 ", " https://blog.example.com "));
        UserLinkResponse github = service.addLink(userId, new UserLinkRequest(null, "https://github.com/octocat"));

        service.updateLink(userId, blog.id(), new UserLinkRequest("기술 블로그", "https://velog.io/@me"));
        service.deleteLink(userId, github.id());

        assertThat(service.getLinks(userId))
                .extracting(UserLinkResponse::title, UserLinkResponse::url)
                .containsExactly(tuple("기술 블로그", "https://velog.io/@me"));
        assertThat(service.getMypage(userId).links()).hasSize(1);
    }

    @Test
    void 개인_링크는_최대_5개까지_등록할_수_있다() {
        for (int i = 0; i < 5; i++) {
            service.addLink(userId, new UserLinkRequest(null, "https://site" + i + ".example.com"));
        }

        assertStatus(HttpStatus.CONFLICT,
                () -> service.addLink(userId, new UserLinkRequest(null, "https://site5.example.com")));
        assertThat(service.getLinks(userId)).hasSize(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://my_blog.tistory.com", "https://한글.kr/글", "HTTPS://Blog.Example.com/path?q=1",
            "https://블로그.한국", "https://xn--hq1bm8jm9l.kr", "http://example.com:8080/a", "http://192.168.0.1:3000"})
    void 밑줄이나_한글_도메인도_정상_주소로_등록된다(String url) {
        assertThat(service.addLink(userId, new UserLinkRequest(null, url)).url()).isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http:/x", "javascript:alert(1)", "ftp://files.example.com", "blog.example.com", "https://", "http://exa mple.com"})
    void http_https가_아닌_링크는_400(String url) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.addLink(userId, new UserLinkRequest(null, url)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://:80", "https://@example.com", "https://google.com@evil.com", "https://localhost",
            "https://example", "https://-bad.com", "https://bad-.com", "https://example..com", "https://.example.com",
            "https://example.com.", "https://exa$mple.com", "https://example.123", "https://example.com:0",
            "https://example.com:99999", "https://example.com:", "https://[::1]"})
    void 호스트_형식이_잘못된_링크는_400(String url) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.addLink(userId, new UserLinkRequest(null, url)));
    }

    @Test
    void 다른_사람의_링크는_수정_삭제할_수_없다() {
        Long otherId = userRepository.save(new UserEntity("s1204@gsm.hs.kr", "이학생", "1204", Role.USER, "1")).getId();
        UserLinkResponse others = service.addLink(otherId, new UserLinkRequest(null, "https://other.example.com"));

        assertStatus(HttpStatus.NOT_FOUND,
                () -> service.updateLink(userId, others.id(), new UserLinkRequest(null, "https://mine.example.com")));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.deleteLink(userId, others.id()));
        assertThat(service.getLinks(otherId)).extracting(UserLinkResponse::url).containsExactly("https://other.example.com");
    }

    private static MockMultipartFile image(String filename) {
        return new MockMultipartFile("file", filename, "image/png", new byte[]{1, 2, 3});
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }
}
