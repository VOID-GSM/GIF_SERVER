package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.entity.AwardType;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.score.service.RankedEntry;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record AwardRanking(
        AwardType type,
        int grade,
        int totalVotes,
        List<RankedEntry<Project>> entries,
        Map<Long, Integer> voteCounts,
        Set<Long> winnerProjectIds,
        Set<Long> excludedProjectIds,
        boolean decidedByJudging) {

    public int voteCountOf(Long projectId) {
        return voteCounts.getOrDefault(projectId, 0);
    }

    public boolean isWinner(Long projectId) {
        return winnerProjectIds.contains(projectId);
    }

    public boolean isExcluded(Long projectId) {
        return excludedProjectIds.contains(projectId);
    }
}
