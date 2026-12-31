package com.example.gifserverv2.domain.score.service;

import com.example.gifserverv2.domain.score.dto.response.GetScoreSummaryResponse;
import com.example.gifserverv2.domain.score.entity.ScoreNotice;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "공지 데이터 파싱 중 오류가 발생했습니다.", e);
        }
    }
}
