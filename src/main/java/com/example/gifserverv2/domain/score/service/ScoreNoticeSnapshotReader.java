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
}
