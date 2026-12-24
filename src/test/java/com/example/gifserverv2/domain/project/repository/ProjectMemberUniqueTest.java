package com.example.gifserverv2.domain.project.repository;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class ProjectMemberUniqueTest {

    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectMemberRepository projectMemberRepository;

    @Test
    void 같은_팀에_같은_사용자는_한_번만_들어간다() {
        Project project = projectRepository.save(Project.builder().name("지프").teamName("보이드").build());
        projectMemberRepository.saveAndFlush(member(project, 1L));

        assertThatThrownBy(() -> projectMemberRepository.saveAndFlush(member(project, 1L)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UK_PROJECT_MEMBER_PROJECT_USER");
    }

    @Test
    void 다른_팀의_소속은_DB_제약으로_막지_않는다() {
        Project first = projectRepository.save(Project.builder().name("지프").teamName("보이드").build());
        Project second = projectRepository.save(Project.builder().name("다른").teamName("다른팀").build());

        projectMemberRepository.saveAndFlush(member(first, 1L));
        projectMemberRepository.saveAndFlush(member(second, 1L));

        assertThat(projectMemberRepository.findAllByUserId(1L)).hasSize(2);
    }

    private static ProjectMember member(Project project, Long userId) {
        return ProjectMember.builder().project(project).userId(userId).role(ClientRole.MEMBER).build();
    }
}
