package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.engagement.entity.ProjectLike;
import com.example.gifserverv2.domain.engagement.repository.ProjectLikeRepository;
import com.example.gifserverv2.domain.project.dto.response.DetailProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.ListProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.PublicDetailProjectResponse;
import com.example.gifserverv2.domain.project.dto.response.UserSearchResponse;
import com.example.gifserverv2.domain.project.entity.NameTranslationJpaEntity;
import com.example.gifserverv2.domain.project.entity.NameTranslationKind;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.event.ProjectNameTranslationRequestedEvent.Name;
import com.example.gifserverv2.domain.project.event.ProjectTranslationRequestedEvent;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.NameTranslationJpaRepository;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.i18n.Language;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import(QueryProjectService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RecordApplicationEvents
class QueryProjectServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Autowired QueryProjectService service;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectLikeRepository likeRepository;
    @Autowired ProjectMemberRepository memberRepository;
    @Autowired UserRepository userRepository;
    @Autowired ApplicationEvents events;
    @Autowired NameTranslationJpaRepository nameTranslationRepository;

    Long likedProjectId;
    Long otherProjectId;

    @BeforeEach
    void setUp() {
        likedProjectId = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build()).getId();
        otherProjectId = projectRepository.save(Project.builder().name("VOID").teamName("보이드").build()).getId();
        likeRepository.save(new ProjectLike(likedProjectId, USER_ID));
        likeRepository.save(new ProjectLike(likedProjectId, OTHER_USER_ID));
    }

    @AfterEach
    void tearDown() {
        likeRepository.deleteAll();
        memberRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
        nameTranslationRepository.deleteAll();
    }

    @Test
    void 팀원_후보_검색은_재학생만_학번순으로_돌려준다() {
        Long late = userRepository.save(new UserEntity("s2102@gsm.hs.kr", "검색학생둘", "2102", Role.USER, "2")).getId();
        Long early = userRepository.save(new UserEntity("s1101@gsm.hs.kr", "검색학생하나", "1101", Role.USER, "1")).getId();
        userRepository.save(new UserEntity("visitor@gmail.com", "검색외부인", null, Role.EXTERNAL));
        userRepository.save(new UserEntity("teacher@gsm.hs.kr", "검색선생님", null, Role.ADMIN, null));
        UserEntity voidStudent = new UserEntity("s1102@gsm.hs.kr", "검색개발팀", "1102", Role.USER, "1");
        voidStudent.updateAdminAdditionalInfo(AdminRole.VOID, "검색개발팀", null, false);
        userRepository.save(voidStudent);

        assertThat(service.searchUsers("검색")).extracting(UserSearchResponse::userId).containsExactly(early, late);
        assertThat(service.searchUsers(" 21 ")).extracting(UserSearchResponse::userId).containsExactly(late);
    }

    @Test
    void 팀원_후보_검색어가_비어_있으면_빈_배열이다() {
        userRepository.save(new UserEntity("s1101@gsm.hs.kr", "학생", "1101", Role.USER, "1"));

        assertThat(service.searchUsers("")).isEmpty();
        assertThat(service.searchUsers("   ")).isEmpty();
        assertThat(service.searchUsers(null)).isEmpty();
    }

    @Test
    void 팀원_후보_검색은_최대_20명까지_돌려준다() {
        for (int i = 0; i < 25; i++) {
            userRepository.save(new UserEntity("s" + (3100 + i) + "@gsm.hs.kr", "많은학생" + i, String.valueOf(3100 + i), Role.USER, "3"));
        }

        assertThat(service.searchUsers("많은학생")).hasSize(20);
    }

    @Test
    void 상세의_팀원에는_프로필_조회용_userId와_계정_유형이_담긴다() {
        Long memberId = userRepository.save(new UserEntity("s24001@gsm.hs.kr", "김학생", "1203", Role.USER)).getId();
        Project project = projectRepository.findById(likedProjectId).orElseThrow();
        memberRepository.save(ProjectMember.builder().project(project).userId(memberId).role(ClientRole.LEADER).part("백엔드").build());

        PublicDetailProjectResponse publicDetail = service.getPublicProject(likedProjectId, null, Language.KO);
        DetailProjectResponse detail = service.getProject(likedProjectId, USER_ID, Language.KO);

        assertThat(publicDetail.members())
                .extracting(PublicDetailProjectResponse.PublicMemberInfo::userId,
                        PublicDetailProjectResponse.PublicMemberInfo::name,
                        PublicDetailProjectResponse.PublicMemberInfo::role,
                        PublicDetailProjectResponse.PublicMemberInfo::accountType)
                .containsExactly(tuple(memberId, "김학생", "LEADER", AccountType.STUDENT));
        assertThat(detail.members())
                .extracting(DetailProjectResponse.MemberInfo::userId, DetailProjectResponse.MemberInfo::accountType)
                .containsExactly(tuple(memberId, AccountType.STUDENT));
    }

    @Test
    void 상세의_팀원은_팀장이_먼저_나머지는_학번순이고_학번이_없는_팀원은_맨_뒤이며_같은_순위는_userId순이다() {
        Project project = projectRepository.findById(likedProjectId).orElseThrow();
        Long late = saveMember(project, "s24002@gsm.hs.kr", "1302", ClientRole.MEMBER);
        Long noNumber = saveMember(project, "s24003@gsm.hs.kr", null, ClientRole.MEMBER);
        memberRepository.save(ProjectMember.builder().project(project).userId(999L).role(ClientRole.MEMBER).part("백엔드").build());
        Long leader = saveMember(project, "s24004@gsm.hs.kr", "2101", ClientRole.LEADER);
        Long early = saveMember(project, "s24005@gsm.hs.kr", "1101", ClientRole.MEMBER);

        List<Long> detail = service.getProject(likedProjectId, USER_ID, Language.KO).members().stream()
                .map(DetailProjectResponse.MemberInfo::userId).toList();
        List<Long> publicDetail = service.getPublicProject(likedProjectId, null, Language.KO).members().stream()
                .map(PublicDetailProjectResponse.PublicMemberInfo::userId).toList();

        for (List<Long> members : List.of(detail, publicDetail)) {
            assertThat(members).containsExactly(leader, early, late, noNumber, 999L);
        }
    }

    private Long saveMember(Project project, String email, String studentNumber, ClientRole role) {
        Long userId = userRepository.save(new UserEntity(email, "학생", studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(role).part("백엔드").build());
        return userId;
    }

    @Test
    void 목록_응답에_좋아요_수와_내_좋아요_여부가_포함된다() {
        List<ListProjectResponse> result = service.getAllProjects(USER_ID);

        assertThat(result)
                .extracting(ListProjectResponse::id, ListProjectResponse::likeCount, ListProjectResponse::isLiked)
                .containsExactlyInAnyOrder(
                        tuple(likedProjectId, 2L, true),
                        tuple(otherProjectId, 0L, false));
    }

    @Test
    void 좋아요를_누르지_않은_사용자는_isLiked가_false다() {
        assertThat(service.getAllProjects(3L))
                .extracting(ListProjectResponse::id, ListProjectResponse::likeCount, ListProjectResponse::isLiked)
                .containsExactlyInAnyOrder(
                        tuple(likedProjectId, 2L, false),
                        tuple(otherProjectId, 0L, false));
    }

    @Test
    void 상세_응답에_좋아요_수와_내_좋아요_여부가_포함된다() {
        DetailProjectResponse liked = service.getProject(likedProjectId, USER_ID, Language.KO);
        DetailProjectResponse notLiked = service.getProject(otherProjectId, USER_ID, Language.KO);

        assertThat(liked.likeCount()).isEqualTo(2);
        assertThat(liked.isLiked()).isTrue();
        assertThat(notLiked.likeCount()).isZero();
        assertThat(notLiked.isLiked()).isFalse();
    }

    @Test
    void 좋아요_여부는_isLiked_키로_직렬화된다() throws Exception {
        String json = new ObjectMapper().writeValueAsString(service.getProject(likedProjectId, USER_ID, Language.KO));

        assertThat(json).contains("\"likeCount\":2").contains("\"isLiked\":true");
    }

    private Long saveDescribedProject(String description) {
        return projectRepository.save(Project.builder()
                .name("GIF").teamName("더모먼트").description(description).build()).getId();
    }

    private void saveJapanese(Long projectId, String descriptionJa) {
        Project project = projectRepository.findById(projectId).orElseThrow();
        project.updateDescriptionJa(descriptionJa, project.descriptionHash());
        projectRepository.save(project);
    }

    private long translationRequests() {
        return events.stream(ProjectTranslationRequestedEvent.class).count();
    }

    @Test
    void 일본어로_조회하면_저장된_번역을_준다() {
        Long projectId = saveDescribedProject("축제 운영 플랫폼입니다.");
        saveJapanese(projectId, "フェスティバル運営プラットフォームです。");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.JA);
        PublicDetailProjectResponse publicDetail = service.getPublicProject(projectId, null, Language.JA);

        assertThat(detail.description()).isEqualTo("フェスティバル運営プラットフォームです。");
        assertThat(detail.descriptionTranslated()).isTrue();
        assertThat(detail.name()).isEqualTo("GIF");
        assertThat(detail.teamName()).isEqualTo("더모먼트");
        assertThat(publicDetail.description()).isEqualTo("フェスティバル運営プラットフォームです。");
        assertThat(publicDetail.descriptionTranslated()).isTrue();
        assertThat(translationRequests()).isZero();
    }

    @Test
    void 한국어로_조회하면_번역이_있어도_원문을_준다() {
        Long projectId = saveDescribedProject("축제 운영 플랫폼입니다.");
        saveJapanese(projectId, "フェスティバル運営プラットフォームです。");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.KO);

        assertThat(detail.description()).isEqualTo("축제 운영 플랫폼입니다.");
        assertThat(detail.descriptionTranslated()).isFalse();
        assertThat(translationRequests()).isZero();
    }

    @Test
    void 번역이_없으면_원문을_주고_번역을_요청한다() {
        Long projectId = saveDescribedProject("축제 운영 플랫폼입니다.");

        PublicDetailProjectResponse detail = service.getPublicProject(projectId, null, Language.JA);

        assertThat(detail.description()).isEqualTo("축제 운영 플랫폼입니다.");
        assertThat(detail.descriptionTranslated()).isFalse();
        assertThat(events.stream(ProjectTranslationRequestedEvent.class))
                .containsExactly(new ProjectTranslationRequestedEvent(projectId));
    }

    @Test
    void 소개가_바뀌면_예전_번역은_쓰지_않는다() {
        Long projectId = saveDescribedProject("축제 운영 플랫폼입니다.");
        saveJapanese(projectId, "フェスティバル運営プラットフォームです。");
        Project project = projectRepository.findById(projectId).orElseThrow();
        project.updateDescription("새로운 소개입니다.");
        projectRepository.save(project);

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.JA);

        assertThat(detail.description()).isEqualTo("새로운 소개입니다.");
        assertThat(detail.descriptionTranslated()).isFalse();
        assertThat(translationRequests()).isEqualTo(1);
    }

    @Test
    void 소개가_없으면_번역을_요청하지_않는다() {
        DetailProjectResponse detail = service.getProject(otherProjectId, USER_ID, Language.JA);

        assertThat(detail.description()).isNull();
        assertThat(detail.descriptionTranslated()).isFalse();
        assertThat(translationRequests()).isZero();
    }
    private Long saveNamedProject(String name, String teamName, String... memberNames) {
        Project project = projectRepository.save(Project.builder().name(name).teamName(teamName).build());
        for (int i = 0; i < memberNames.length; i++) {
            Long userId = userRepository.save(new UserEntity("s2400" + i + "@gsm.hs.kr", memberNames[i], "120" + i, Role.USER)).getId();
            memberRepository.save(ProjectMember.builder().project(project).userId(userId)
                    .role(i == 0 ? ClientRole.LEADER : ClientRole.MEMBER).part("백엔드").build());
        }
        return project.getId();
    }

    private void saveNameJa(NameTranslationKind kind, String source, String ja) {
        nameTranslationRepository.save(new NameTranslationJpaEntity(kind, source, ja, Instant.parse("2026-11-30T00:00:00Z")));
    }

    private List<ProjectNameTranslationRequestedEvent> nameRequests() {
        return events.stream(ProjectNameTranslationRequestedEvent.class).toList();
    }

    @Test
    void 일본어로_조회하면_저장된_이름_표기를_준다() {
        Long projectId = saveNamedProject("텍사스", "햇살", "이하경");
        saveNameJa(NameTranslationKind.TITLE, "텍사스", "テキサス");
        saveNameJa(NameTranslationKind.TITLE, "햇살", "ヘッサル");
        saveNameJa(NameTranslationKind.PERSON, "이하경", "イ・ハギョン");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.JA);
        PublicDetailProjectResponse publicDetail = service.getPublicProject(projectId, null, Language.JA);

        assertThat(detail.name()).isEqualTo("テキサス");
        assertThat(detail.teamName()).isEqualTo("ヘッサル");
        assertThat(detail.members()).extracting(DetailProjectResponse.MemberInfo::name).containsExactly("イ・ハギョン");
        assertThat(detail.members()).extracting(DetailProjectResponse.MemberInfo::studentNumber).containsExactly("1200");
        assertThat(publicDetail.name()).isEqualTo("テキサス");
        assertThat(publicDetail.teamName()).isEqualTo("ヘッサル");
        assertThat(publicDetail.members()).extracting(PublicDetailProjectResponse.PublicMemberInfo::name)
                .containsExactly("イ・ハギョン");
        assertThat(nameRequests()).isEmpty();
    }

    @Test
    void 한국어로_조회하면_이름_표기가_있어도_원문을_주고_요청하지_않는다() {
        Long projectId = saveNamedProject("텍사스", "햇살", "이하경");
        saveNameJa(NameTranslationKind.TITLE, "텍사스", "テキサス");
        saveNameJa(NameTranslationKind.PERSON, "이하경", "イ・ハギョン");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.KO);
        PublicDetailProjectResponse publicDetail = service.getPublicProject(projectId, null, Language.KO);

        assertThat(detail.name()).isEqualTo("텍사스");
        assertThat(detail.teamName()).isEqualTo("햇살");
        assertThat(detail.members()).extracting(DetailProjectResponse.MemberInfo::name).containsExactly("이하경");
        assertThat(publicDetail.members()).extracting(PublicDetailProjectResponse.PublicMemberInfo::name)
                .containsExactly("이하경");
        assertThat(nameRequests()).isEmpty();
    }

    @Test
    void 표기가_없는_이름은_원문을_주고_없는_이름만_요청한다() {
        Long projectId = saveNamedProject("텍사스", "포비", "이하경", "김학생");
        saveNameJa(NameTranslationKind.TITLE, "텍사스", "テキサス");
        saveNameJa(NameTranslationKind.PERSON, "이하경", "イ・ハギョン");

        PublicDetailProjectResponse detail = service.getPublicProject(projectId, null, Language.JA);

        assertThat(detail.name()).isEqualTo("テキサス");
        assertThat(detail.teamName()).isEqualTo("포비");
        assertThat(detail.members()).extracting(PublicDetailProjectResponse.PublicMemberInfo::name)
                .containsExactly("イ・ハギョン", "김학생");
        assertThat(nameRequests()).containsExactly(new ProjectNameTranslationRequestedEvent(projectId, List.of(
                new Name(NameTranslationKind.TITLE, "포비"),
                new Name(NameTranslationKind.PERSON, "김학생"))));
    }

    @Test
    void 종류가_다르면_같은_원문의_표기를_쓰지_않는다() {
        Long projectId = saveNamedProject("이하경", "VOID", "이하경");
        saveNameJa(NameTranslationKind.PERSON, "이하경", "イ・ハギョン");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.JA);

        assertThat(detail.name()).isEqualTo("이하경");
        assertThat(detail.members()).extracting(DetailProjectResponse.MemberInfo::name).containsExactly("イ・ハギョン");
        assertThat(nameRequests()).containsExactly(new ProjectNameTranslationRequestedEvent(projectId,
                List.of(new Name(NameTranslationKind.TITLE, "이하경"))));
    }

    @Test
    void 한글이_없는_이름은_원문_그대로_주고_요청하지_않는다() {
        Long projectId = saveNamedProject("GIF", "VOID", "John");

        DetailProjectResponse detail = service.getProject(projectId, USER_ID, Language.JA);

        assertThat(detail.name()).isEqualTo("GIF");
        assertThat(detail.teamName()).isEqualTo("VOID");
        assertThat(detail.members()).extracting(DetailProjectResponse.MemberInfo::name).containsExactly("John");
        assertThat(nameRequests()).isEmpty();
    }

    @Test
    void 사용자를_찾을_수_없는_팀원의_이름은_일본어로_조회해도_null이다() {
        Project project = projectRepository.findById(likedProjectId).orElseThrow();
        memberRepository.save(ProjectMember.builder().project(project).userId(999L).role(ClientRole.MEMBER).part("백엔드").build());

        PublicDetailProjectResponse detail = service.getPublicProject(likedProjectId, null, Language.JA);

        assertThat(detail.members()).extracting(PublicDetailProjectResponse.PublicMemberInfo::name).containsExactly((String) null);
        assertThat(nameRequests()).containsExactly(new ProjectNameTranslationRequestedEvent(likedProjectId,
                List.of(new Name(NameTranslationKind.TITLE, "더모먼트"))));
    }

    // ===== 프로젝트명·팀명 검색 (#413) =====

    @Test
    void 검색은_프로젝트명과_팀명의_일부로_대소문자_없이_찾는다() {
        assertThat(service.searchProjects("gi", null, null)).extracting(ListProjectResponse::id)
                .containsExactly(likedProjectId);
        assertThat(service.searchProjects("보이", null, null)).extracting(ListProjectResponse::id)
                .containsExactly(otherProjectId);
        assertThat(service.searchProjects("VoId", null, null)).extracting(ListProjectResponse::id)
                .containsExactly(otherProjectId);
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_와일드카드가_아니라_글자로_찾는다() {
        Long percent = projectRepository.save(Project.builder().name("100%달성").teamName("퍼센트").build()).getId();
        Long underscore = projectRepository.save(Project.builder().name("snake_case").teamName("밑줄").build()).getId();
        Long bang = projectRepository.save(Project.builder().name("앗!").teamName("느낌표").build()).getId();

        assertThat(service.searchProjects("%", null, null)).extracting(ListProjectResponse::id).containsExactly(percent);
        assertThat(service.searchProjects("_", null, null)).extracting(ListProjectResponse::id).containsExactly(underscore);
        assertThat(service.searchProjects("!", null, null)).extracting(ListProjectResponse::id).containsExactly(bang);
    }

    @Test
    void 검색_결과는_학년순이고_학년이_없으면_맨_뒤이며_같은_학년은_id순이다() {
        Long secondGrade = projectRepository.save(Project.builder().name("검색B").teamName("팀B").grade(2).build()).getId();
        Long noGrade = projectRepository.save(Project.builder().name("검색C").teamName("팀C").build()).getId();
        Long firstGradeA = projectRepository.save(Project.builder().name("검색A1").teamName("팀A1").grade(1).build()).getId();
        Long firstGradeB = projectRepository.save(Project.builder().name("검색A2").teamName("팀A2").grade(1).build()).getId();

        assertThat(service.searchProjects("검색", null, null)).extracting(ListProjectResponse::id)
                .containsExactly(firstGradeA, firstGradeB, secondGrade, noGrade);
    }

    @Test
    void 검색에_학년을_주면_학년별_목록과_같이_팀원_학번으로_거른다() {
        Project gif = projectRepository.findById(likedProjectId).orElseThrow();
        Project voidProject = projectRepository.findById(otherProjectId).orElseThrow();
        saveMember(gif, "s24011@gsm.hs.kr", "1101", ClientRole.LEADER);
        saveMember(voidProject, "s24012@gsm.hs.kr", "2101", ClientRole.LEADER);
        // 1학년 팀원이 둘이어도 한 번만 나온다
        Project joint = projectRepository.save(Project.builder().name("GIF VOID").teamName("합동").build());
        saveMember(joint, "s24013@gsm.hs.kr", "1102", ClientRole.LEADER);
        saveMember(joint, "s24014@gsm.hs.kr", "1103", ClientRole.MEMBER);

        assertThat(service.searchProjects("void", 2, null)).extracting(ListProjectResponse::id)
                .containsExactly(otherProjectId);
        assertThat(service.searchProjects("gif", 1, null)).extracting(ListProjectResponse::id)
                .containsExactly(likedProjectId, joint.getId());
    }

    @Test
    void 검색_응답은_목록과_같이_좋아요_수와_내_좋아요_여부를_담고_비로그인이면_false다() {
        ListProjectResponse loggedIn = service.searchProjects("GIF", null, USER_ID).get(0);
        ListProjectResponse anonymous = service.searchProjects("GIF", null, null).get(0);

        assertThat(loggedIn.likeCount()).isEqualTo(2);
        assertThat(loggedIn.isLiked()).isTrue();
        assertThat(anonymous.likeCount()).isEqualTo(2);
        assertThat(anonymous.isLiked()).isFalse();
    }

    @Test
    void 검색어는_앞뒤_공백을_지우고_쓰며_비었거나_공백뿐이면_400이다() {
        assertThat(service.searchProjects("  gif  ", null, null)).extracting(ListProjectResponse::id)
                .containsExactly(likedProjectId);
        for (String blank : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> service.searchProjects(blank, null, null))
                    .isInstanceOfSatisfying(ProjectException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }

    @Test
    void 검색_결과가_없으면_빈_배열이다() {
        assertThat(service.searchProjects("없는프로젝트", null, USER_ID)).isEmpty();
    }
}
