package com.example.gifserverv2.domain.score.exception;

import com.example.gifserverv2.domain.score.entity.ScoreCategory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ScoreException extends ResponseStatusException {

    public ScoreException(HttpStatus status, String message) {
        super(status, message);
    }

    public ScoreException(HttpStatus status, String message, Throwable cause) {
        super(status, message, cause);
    }

    public static ScoreException invalidGrade() {
        return new ScoreException(HttpStatus.BAD_REQUEST, "학년은 1 또는 2여야 합니다.");
    }

    public static ScoreException duplicateVoteProject() {
        return new ScoreException(HttpStatus.BAD_REQUEST, "1·2·3등에 같은 팀을 중복해서 고를 수 없습니다.");
    }

    public static ScoreException projectNotFound() {
        return new ScoreException(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다.");
    }

    public static ScoreException projectNotInGrade() {
        return new ScoreException(HttpStatus.BAD_REQUEST, "해당 학년의 프로젝트가 아닙니다.");
    }

    public static ScoreException outOfEvaluationPeriod(ScoreCategory category) {
        if (category == ScoreCategory.VOTE) {
            return new ScoreException(HttpStatus.BAD_REQUEST, "순위 투표 기간이 아닙니다.");
        }
        return new ScoreException(HttpStatus.BAD_REQUEST, category + " 영역의 평가 기간이 아닙니다.");
    }

    public static ScoreException voteConflict() {
        return voteConflict(null);
    }

    public static ScoreException voteConflict(Throwable cause) {
        return new ScoreException(HttpStatus.CONFLICT, "동시에 투표 저장 요청이 들어왔습니다. 다시 시도해 주세요.", cause);
    }

    public static ScoreException noticeParseFailed(Throwable cause) {
        return new ScoreException(HttpStatus.INTERNAL_SERVER_ERROR, "공지 데이터 파싱 중 오류가 발생했습니다.", cause);
    }

    public static ScoreException rankNotPublished() {
        return new ScoreException(HttpStatus.FORBIDDEN, "순위가 아직 공개되지 않았습니다.");
    }

    public static ScoreException voteResultForbidden() {
        return new ScoreException(HttpStatus.FORBIDDEN, "투표 결과를 조회할 권한이 없습니다.");
    }

    public static ScoreException voterListForbidden() {
        return new ScoreException(HttpStatus.FORBIDDEN, "투표 현황을 조회할 권한이 없습니다.");
    }
}
