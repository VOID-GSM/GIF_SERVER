package com.example.gifserverv2.domain.engagement.service;

import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserPageResponse;
import com.example.gifserverv2.domain.engagement.entity.ProjectLike;
import com.example.gifserverv2.domain.engagement.repository.ProjectLikeRepository;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class ProjectLikeUserService {

    private static final ZoneId SERVER_ZONE = ZoneId.of("Asia/Seoul");

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final ProjectLikeRepository likeRepository;
    private final LikeUserReader likeUserReader;

    @Transactional(readOnly = true)
    public GetLikeUserPageResponse getLikeUsers(Long userId, Long projectId, Integer page, Integer size) {
        if (!projectRepository.existsById(projectId)) {
            throw ProjectException.notFound();
        }
        if (!projectMemberRepository.existsByProjectIdAndUserId(projectId, userId)) {
            throw ProjectException.notMember();
        }
        return likeUserReader.read(
                likeRepository.findAllByProjectIdOrderByCreatedAtDescIdDesc(projectId, LikeUserReader.pageOf(page, size)),
                ProjectLike::getUserId, ProjectLikeUserService::likedAt);
    }

    private static Instant likedAt(ProjectLike like) {
        return like.getCreatedAt() == null ? null : like.getCreatedAt().atZone(SERVER_ZONE).toInstant();
    }
}
