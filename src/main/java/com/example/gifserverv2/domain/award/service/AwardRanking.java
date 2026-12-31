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

    /** 심사로 빠진 팀과 순위만 같은 것은 동점으로 보지 않는다. 동점 결정 대상(tiedProjectIds)과 어긋나지 않게 한다. */
    public boolean isTied(RankedEntry<Project> entry) {
        boolean excluded = isExcluded(entry.item().getId());
        return entries.stream()
                .filter(other -> other.rank() == entry.rank())
                .filter(other -> isExcluded(other.item().getId()) == excluded)
                .count() > 1;
    }

    public boolean isExcluded(Long projectId) {
        return excludedProjectIds.contains(projectId);
    }
}
