package com.example.gifserverv2.domain.ai.service;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiSummaryPersistenceService {

    private final ProjectRepository projectRepository;

    public record SummaryContext(String cachedSummary, String prompt) {
        public static SummaryContext cached(String summary) {
            return new SummaryContext(summary, null);
        }

        public static SummaryContext toGenerate(String prompt) {
            return new SummaryContext(null, prompt);
        }
    }

    @Transactional(readOnly = true)
    public SummaryContext loadProjectContext(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(ProjectException::notFound);

        if (project.getAiSummary() != null) {
            return SummaryContext.cached(project.getAiSummary());
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("다음 프로젝트 정보를 한줄로 요약해주세요. 프로젝트명·팀명은 참고만 하고 요약에 넣지 마세요:\n\n");
        prompt.append("프로젝트명: ").append(project.getName()).append("\n");
        prompt.append("팀명: ").append(project.getTeamName()).append("\n");
        if (project.getDescription() != null) {
            prompt.append("설명: ").append(project.getDescription()).append("\n");
        }

        return SummaryContext.toGenerate(prompt.toString());
    }

    @Transactional
    public void saveProjectSummary(Long projectId, String summary) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(ProjectException::notFound);
        project.updateAiSummary(summary);
        projectRepository.save(project);
    }

    public record JapaneseSummaryContext(String cachedSummaryJa, String projectName, String teamName) {}

    @Transactional(readOnly = true)
    public JapaneseSummaryContext loadProjectJapaneseSummaryContext(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(ProjectException::notFound);
        return new JapaneseSummaryContext(project.getAiSummaryJa(), project.getName(), project.getTeamName());
    }

    // 번역하는 사이 한국어 요약이 바뀌었으면 옛 요약의 번역이므로 저장하지 않는다.
    @Transactional
    public void saveProjectSummaryJa(Long projectId, String sourceSummary, String summaryJa) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(ProjectException::notFound);
        if (sourceSummary.equals(project.getAiSummary())) {
            project.updateAiSummaryJa(summaryJa);
        }
    }
}
