package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.example.gifserverv2.domain.score.exception.ScoreException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ScoreNoticeSnapshotReader {

    private final ObjectMapper objectMapper;

    public List<GetScoreSummaryResponse> read(ScoreNotice notice) {
        try {
            return objectMapper.readValue(notice.getSnapshot(), new TypeReference<>() {
            });
        } catch (Exception e) {
            throw ScoreException.noticeParseFailed(e);
        }
    }

    /** 순위가 담긴 항목만 읽는다. 순위가 없는 이전 형식(#350 이전) 공지면 빈 목록이다. */
    public List<GetScoreSummaryResponse> readRanked(ScoreNotice notice) {
        return read(notice).stream()
                .filter(summary -> summary.grade() != null && summary.rank() != null && summary.totalScore() != null)
                .toList();
    }
}
