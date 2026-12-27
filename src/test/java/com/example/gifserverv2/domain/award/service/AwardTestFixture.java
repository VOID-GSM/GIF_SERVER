package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.entity.AwardSettingJpaEntity;
import com.example.gifserverv2.domain.award.repository.AwardSettingJpaRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.exception.ErrorCodeProvider;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class AwardTestFixture {

    record Team(Long projectId, Long memberUserId) {
    }

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final AwardSettingJpaRepository settingRepository;
    private final AtomicInteger seq = new AtomicInteger();

    AwardTestFixture(ProjectRepository projectRepository, ProjectMemberRepository memberRepository,
                     UserRepository userRepository, AwardSettingJpaRepository settingRepository) {
        this.projectRepository = projectRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.settingRepository = settingRepository;
    }

    Team team(String teamName, int grade) {
        return team(teamName, grade, null);
    }

    Team team(String teamName, int grade, String aiSummary) {
        Project project = projectRepository.save(Project.builder()
                .name(teamName + "프로젝트").teamName(teamName).logo(teamName + ".png").aiSummary(aiSummary).build());
        int n = seq.incrementAndGet();
        String studentNumber = grade + String.format("%03d", n);
        Long userId = userRepository.save(
                new UserEntity("s" + studentNumber + "@gsm.hs.kr", "학생" + n, studentNumber, Role.USER)).getId();
        memberRepository.save(ProjectMember.builder().project(project).userId(userId).role(ClientRole.LEADER).part("백엔드").build());
        return new Team(project.getId(), userId);
    }

    Long externalUser() {
        int n = seq.incrementAndGet();
        return userRepository.save(new UserEntity("ext" + n + "@gmail.com", "외부" + n, null, Role.EXTERNAL)).getId();
    }

    void saveSetting(boolean student, boolean teacher, boolean external, boolean worst,
                     LocalDateTime startAt, LocalDateTime endAt,
                     boolean popularPublished, boolean worstPublished, boolean showVoteCount) {
        saveSetting(student, teacher, external, worst, startAt, endAt, popularPublished, worstPublished, showVoteCount,
                LocalDateTime.now());
    }

    /** savedAt 은 설정을 저장한 시각(updatedAt). 기간이 없을 때 기본 기간의 연도가 된다 */
    void saveSetting(boolean student, boolean teacher, boolean external, boolean worst,
                     LocalDateTime startAt, LocalDateTime endAt,
                     boolean popularPublished, boolean worstPublished, boolean showVoteCount, LocalDateTime savedAt) {
        AwardSettingJpaEntity setting = settingRepository.findById(AwardSettingJpaEntity.SINGLETON_ID)
                .orElseGet(AwardSettingJpaEntity::defaults);
        setting.update(student, teacher, external, worst, startAt, endAt,
                popularPublished, worstPublished, showVoteCount, 1L, savedAt);
        settingRepository.save(setting);
    }

    void openVoting(boolean student, boolean teacher, boolean external, boolean worst) {
        LocalDateTime now = LocalDateTime.now();
        saveSetting(student, teacher, external, worst, now.minusHours(1), now.plusHours(1), false, false, false);
    }

    static AuthenticatedUser student(Long userId) {
        return new AuthenticatedUser(userId, "s" + userId + "@gsm.hs.kr", "학생", "1101", Role.USER, null, null, false,
                ClientRole.MEMBER);
    }

    static AuthenticatedUser teacher(Long userId, AdminRole adminRole) {
        return new AuthenticatedUser(userId, "t" + userId + "@gsm.hs.kr", "선생님", null, Role.ADMIN, adminRole, null,
                false, null);
    }

    static AuthenticatedUser external(Long userId) {
        return new AuthenticatedUser(userId, "e" + userId + "@gmail.com", "외부", null, Role.EXTERNAL, null, null, false,
                null);
    }

    static void assertAwardError(ThrowingCallable call, HttpStatus status, String code) {
        assertThatThrownBy(call)
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    assertThat(((ResponseStatusException) e).getStatusCode()).isEqualTo(status);
                    assertThat(((ErrorCodeProvider) e).getCode()).isEqualTo(code);
                });
    }
}
