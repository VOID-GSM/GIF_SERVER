package com.example.gifserverv2.domain.project.service;

import com.example.gifserverv2.domain.project.dto.request.CreateProjectLinkRequest;
import com.example.gifserverv2.domain.project.dto.response.ProjectLinkResponse;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.entity.ProjectLink;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.ProjectLinkRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ProjectLinkService.class, QueryProjectService.class})
class ProjectLinkServiceTest {

    @Autowired ProjectLinkService service;
    @Autowired ProjectRepository projectRepository;
    @Autowired ProjectLinkRepository linkRepository;

    @Test
    void 그_프로젝트의_링크만_돌려주고_링크가_없으면_빈_배열이다() {
        Project gif = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build());
        Project other = projectRepository.save(Project.builder().name("VOID").teamName("보이드").build());
        Project empty = projectRepository.save(Project.builder().name("빈팀").teamName("링크없음").build());
        linkRepository.save(ProjectLink.builder().project(gif).title("GitHub").url("https://github.com/VOID-GSM").build());
        linkRepository.save(ProjectLink.builder().project(other).title("배포").url("https://example.com").build());

        assertThat(service.getLinks(gif.getId())).extracting(ProjectLinkResponse::title).containsExactly("GitHub");
        assertThat(service.getLinks(empty.getId())).isEmpty();
    }

    @Test
    void 없는_프로젝트의_링크_조회는_상세와_같이_404다() {
        assertThatThrownBy(() -> service.getLinks(999_999L))
                .isInstanceOfSatisfying(ProjectException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void 팀원이_아니면_링크를_추가할_수_없다() {
        Long projectId = projectRepository.save(Project.builder().name("GIF").teamName("더모먼트").build()).getId();

        assertThatThrownBy(() -> service.createLink(projectId, 1L, new CreateProjectLinkRequest("GitHub", "https://github.com")))
                .isInstanceOfSatisfying(ProjectException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
