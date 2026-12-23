package com.example.gifserverv2.domain.award.exception;

import com.example.gifserverv2.global.exception.ErrorCodeProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class AwardException extends ResponseStatusException implements ErrorCodeProvider {

    private final AwardErrorCode errorCode;

    private AwardException(HttpStatus status, AwardErrorCode errorCode, String message, Throwable cause) {
        super(status, message, cause);
        this.errorCode = errorCode;
    }

    private AwardException(HttpStatus status, AwardErrorCode errorCode, String message) {
        this(status, errorCode, message, null);
    }

    @Override
    public String getCode() {
        return errorCode.name();
    }

    public AwardErrorCode getErrorCode() {
        return errorCode;
    }

    public static AwardException invalidGrade() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.INVALID_GRADE,
                "학년은 1 또는 2여야 합니다.");
    }

    public static AwardException voterNotAllowed() {
        return new AwardException(HttpStatus.FORBIDDEN, AwardErrorCode.VOTER_NOT_ALLOWED,
                "이 계정은 투표할 수 없습니다.");
    }

    public static AwardException voterTypeDisabled() {
        return new AwardException(HttpStatus.FORBIDDEN, AwardErrorCode.VOTER_TYPE_DISABLED,
                "지금은 이 계정 유형의 투표가 열려 있지 않습니다.");
    }

    public static AwardException outOfVotingPeriod() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.OUT_OF_VOTING_PERIOD,
                "투표 기간이 아닙니다.");
    }

    public static AwardException awardTypeDisabled() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.AWARD_TYPE_DISABLED,
                "이 상의 투표가 열려 있지 않습니다.");
    }

    public static AwardException projectNotFound() {
        return new AwardException(HttpStatus.NOT_FOUND, AwardErrorCode.PROJECT_NOT_FOUND,
                "프로젝트를 찾을 수 없습니다.");
    }

    public static AwardException projectNotInGrade() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.PROJECT_NOT_IN_GRADE,
                "해당 학년의 프로젝트가 아닙니다.");
    }

    public static AwardException ownTeamVote() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.OWN_TEAM_VOTE,
                "자기 팀에는 투표할 수 없습니다.");
    }

    public static AwardException voteConflict(Throwable cause) {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.VOTE_CONFLICT,
                "동시에 투표 저장 요청이 들어왔습니다. 다시 시도해 주세요.", cause);
    }

    public static AwardException settingsForbidden() {
        return new AwardException(HttpStatus.FORBIDDEN, AwardErrorCode.SETTINGS_FORBIDDEN,
                "투표 설정 권한이 없습니다. (Master 선생님 전용)");
    }

    public static AwardException invalidVotingPeriod() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.INVALID_VOTING_PERIOD,
                "투표 시작 시각은 종료 시각보다 이전이어야 합니다.");
    }

    public static AwardException publishWhileVoting() {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.PUBLISH_WHILE_VOTING,
                "투표가 끝나기 전에는 결과를 공개할 수 없습니다.");
    }

    public static AwardException settingsConflict(Throwable cause) {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.SETTINGS_CONFLICT,
                "동시에 설정 저장 요청이 들어왔습니다. 다시 시도해 주세요.", cause);
    }

    public static AwardException resultForbidden() {
        return new AwardException(HttpStatus.FORBIDDEN, AwardErrorCode.RESULT_FORBIDDEN,
                "투표 결과를 조회할 권한이 없습니다.");
    }
}
