package com.example.gifserverv2.domain.engagement.service;

import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserPageResponse;
import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserResponse;
import com.example.gifserverv2.domain.engagement.entity.ProjectLike;
import com.example.gifserverv2.domain.engagement.repository.ProjectLikeRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.retrospective.entity.Retrospective;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCategory;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveCommentLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveLikeJpaEntity;
import com.example.gifserverv2.domain.retrospective.entity.RetrospectiveVisibility;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveCommentLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveLikeJpaRepository;
import com.example.gifserverv2.domain.retrospective.repository.RetrospectiveRepository;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveLikeUserService;
import com.example.gifserverv2.domain.user.entity.AccountType;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({RetrospectiveLikeUserService.class, ProjectLikeUserService.class, LikeUserReader.class})
class LikeUserServiceTest {

    @Autowired RetrospectiveLikeUserService retrospectiveLikeUserService;
    @Autowired ProjectLikeUserService projectLikeUserService;
    @Autowired UserRepository userRepository;
    @Autowired RetrospectiveRepository retrospectiveRepository;
    @Autowired RetrospectiveCommentJpaRepository commentRepository;
    @Autowired RetrospectiveLikeJpaRepository likeRepository;
    @Autowired RetrospectiveCommentLikeJpaRepository commentLikeRepository;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;
    @Autowired ProjectLikeRepository projectLikeRepository;

    Long authorId;
    Long studentId;
    Long teacherId;
    Long externalId;
    Long postId;
    Long commentId;
    Long projectId;

    @BeforeEach
    void setUp() {
        authorId = user("a@gsm.hs.kr", "작성자", "2101", Role.USER);
        UserEntity student = new UserEntity("b@gsm.hs.kr", "학생", "2102", Role.USER);
        student.changeProfileImageUrl("https://api.gif.io.kr/files/profile/b.png");
        studentId = userRepository.save(student).getId();
        teacherId = user("t@gsm.hs.kr", "선생님", null, Role.ADMIN);
        externalId = user("e@gmail.com", "외부인", null, Role.EXTERNAL);

        postId = retrospectiveRepository.save(Retrospective.builder().userId(authorId).title("회고").content("내용")
                .category(RetrospectiveCategory.RETROSPECTIVE).visibility(RetrospectiveVisibility.PUBLIC).isDraft(false)
                .build()).getId();
        commentId = commentRepository.save(new RetrospectiveCommentJpaEntity(postId, studentId, "학생", "댓글")).getId();

        Project project = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        projectId = project.getId();
        projectMemberRepository.save(ProjectMember.builder()
                .project(project).userId(authorId).role(ClientRole.LEADER).part("BE").build());
    }

    private Long user(String email, String name, String studentNumber, Role role) {
        return userRepository.save(new UserEntity(email, name, studentNumber, role)).getId();
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(status.value()));
    }

    @Test
    void 작성자는_좋아요한_사람을_최근_순으로_본다() {
        likeRepository.save(new RetrospectiveLikeJpaEntity(postId, studentId));
        likeRepository.save(new RetrospectiveLikeJpaEntity(postId, teacherId));
        likeRepository.save(new RetrospectiveLikeJpaEntity(postId, 9999L));

        GetLikeUserPageResponse page = retrospectiveLikeUserService.getLikeUsers(authorId, postId, 1, 2);

        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.content())
                .extracting(GetLikeUserResponse::userId, GetLikeUserResponse::name, GetLikeUserResponse::accountType)
                .containsExactly(tuple(9999L, null, null), tuple(teacherId, "선생님", AccountType.TEACHER));
        GetLikeUserResponse last = retrospectiveLikeUserService.getLikeUsers(authorId, postId, 2, 2).content().get(0);
        assertThat(last.userId()).isEqualTo(studentId);
        assertThat(last.profileImage()).isEqualTo("https://api.gif.io.kr/files/profile/b.png");
        assertThat(last.accountType()).isEqualTo(AccountType.STUDENT);
        assertThat(last.likedAt()).isNotNull();
    }

    @Test
    void 작성자가_아니면_회고록_좋아요_목록은_403이고_임시_저장은_404다() {
        for (Long caller : new Long[]{studentId, teacherId, externalId}) {
            assertStatus(() -> retrospectiveLikeUserService.getLikeUsers(caller, postId, 1, 20), HttpStatus.FORBIDDEN);
        }
        Long draftId = retrospectiveRepository.save(Retrospective.builder().userId(authorId).isDraft(true).build()).getId();
        assertStatus(() -> retrospectiveLikeUserService.getLikeUsers(authorId, draftId, 1, 20), HttpStatus.NOT_FOUND);
        assertStatus(() -> retrospectiveLikeUserService.getLikeUsers(authorId, 9999L, 1, 20), HttpStatus.NOT_FOUND);
    }

    @Test
    void 댓글_작성자만_댓글_좋아요_목록을_보고_숨김_삭제된_댓글은_404다() {
        commentLikeRepository.save(new RetrospectiveCommentLikeJpaEntity(commentId, authorId));

        assertThat(retrospectiveLikeUserService.getCommentLikeUsers(studentId, postId, commentId, 1, 20).content())
                .extracting(GetLikeUserResponse::userId).containsExactly(authorId);
        for (Long caller : new Long[]{authorId, teacherId, externalId}) {
            assertStatus(() -> retrospectiveLikeUserService.getCommentLikeUsers(caller, postId, commentId, 1, 20),
                    HttpStatus.FORBIDDEN);
        }

        Long otherPostId = retrospectiveRepository.save(Retrospective.builder().userId(authorId).title("다른 회고")
                .content("내용").category(RetrospectiveCategory.RETROSPECTIVE)
                .visibility(RetrospectiveVisibility.PUBLIC).isDraft(false).build()).getId();
        assertStatus(() -> retrospectiveLikeUserService.getCommentLikeUsers(studentId, otherPostId, commentId, 1, 20),
                HttpStatus.NOT_FOUND);

        RetrospectiveCommentJpaEntity comment = commentRepository.findById(commentId).orElseThrow();
        comment.hide();
        commentRepository.saveAndFlush(comment);
        assertStatus(() -> retrospectiveLikeUserService.getCommentLikeUsers(studentId, postId, commentId, 1, 20),
                HttpStatus.NOT_FOUND);
    }

    @Test
    void 프로젝트_좋아요_목록은_팀원만_보고_페이지_크기를_보정한다() {
        projectLikeRepository.save(new ProjectLike(projectId, studentId));
        projectLikeRepository.save(new ProjectLike(projectId, externalId));

        GetLikeUserPageResponse page = projectLikeUserService.getLikeUsers(authorId, projectId, 0, 100);
        assertThat(page.content()).extracting(GetLikeUserResponse::userId, GetLikeUserResponse::accountType)
                .containsExactly(tuple(externalId, AccountType.EXTERNAL), tuple(studentId, AccountType.STUDENT));
        assertThat(page.content()).allSatisfy(user -> assertThat(user.likedAt()).isNotNull());

        for (Long caller : new Long[]{studentId, teacherId, externalId}) {
            assertStatus(() -> projectLikeUserService.getLikeUsers(caller, projectId, 1, 20), HttpStatus.FORBIDDEN);
        }
        assertStatus(() -> projectLikeUserService.getLikeUsers(authorId, 9999L, 1, 20), HttpStatus.NOT_FOUND);
    }
}
