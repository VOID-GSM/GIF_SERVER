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

    public static AwardException sameTeamVote() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.SAME_TEAM_VOTE,
                "인기상과 워스트상은 같은 팀에 투표할 수 없습니다.");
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

    public static AwardException settingsConflict(Throwable cause) {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.SETTINGS_CONFLICT,
                "동시에 설정 저장 요청이 들어왔습니다. 다시 시도해 주세요.", cause);
    }

    public static AwardException votingNotEnded() {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.VOTING_NOT_ENDED,
                "투표가 끝나고 30초가 지난 뒤에 수상팀을 정할 수 있습니다.");
    }

    public static AwardException notTied() {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.NOT_TIED,
                "동점인 팀이 없어 수상팀을 따로 정할 수 없습니다.");
    }

    public static AwardException projectNotTied() {
        return new AwardException(HttpStatus.BAD_REQUEST, AwardErrorCode.PROJECT_NOT_TIED,
                "동점인 팀 중에서 골라 주세요.");
    }

    public static AwardException tieDecisionConflict(Throwable cause) {
        return new AwardException(HttpStatus.CONFLICT, AwardErrorCode.TIE_DECISION_CONFLICT,
                "동시에 수상팀을 정하거나 취소하는 요청이 들어왔습니다. 다시 시도해 주세요.", cause);
    }

    public static AwardException resultForbidden() {
        return new AwardException(HttpStatus.FORBIDDEN, AwardErrorCode.RESULT_FORBIDDEN,
                "투표 결과를 조회할 권한이 없습니다.");
    }
}
