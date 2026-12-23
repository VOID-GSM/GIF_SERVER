package com.example.gifserverv2.domain.form.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

public class FormException extends ResponseStatusException {

    public FormException(HttpStatus status, String message) {
        super(status, message);
    }

    public static FormException notFound() {
        return new FormException(HttpStatus.NOT_FOUND, "양식을 찾을 수 없습니다.");
    }

    public static FormException fieldNotFound() {
        return new FormException(HttpStatus.NOT_FOUND, "양식 항목을 찾을 수 없습니다.");
    }

    public static FormException fieldNotInForm() {
        return new FormException(HttpStatus.BAD_REQUEST, "해당 양식에 존재하지 않는 항목입니다.");
    }

    public static FormException deadlinePassed() {
        return new FormException(HttpStatus.BAD_REQUEST, "마감일이 지난 양식은 수정할 수 없습니다.");
    }

    public static FormException deadlineInPast() {
        return new FormException(HttpStatus.BAD_REQUEST, "마감일은 현재 시각 이후로 설정해야 합니다.");
    }

    public static FormException alreadyAnnounced() {
        return new FormException(HttpStatus.BAD_REQUEST, "이미 공지된 양식은 수정할 수 없습니다.");
    }

    public static FormException alreadySubmitted() {

        return new FormException(HttpStatus.CONFLICT, "이미 제출한 양식입니다.");
    }

    public static FormException notAnnounced() {

        return new FormException(HttpStatus.BAD_REQUEST, "공지되지 않은 양식입니다.");
    }

    public static FormException notSubmitted() {

        return new FormException(HttpStatus.NOT_FOUND, "제출한 양식이 없습니다.");
    }

    public static FormException ownTeamSubmitForbidden() {
        return new FormException(HttpStatus.FORBIDDEN, "자기 팀 제출의 마감 준수 여부는 변경할 수 없습니다.");
    }

    public static FormException incompleteForm() {
        return new FormException(HttpStatus.BAD_REQUEST, "제목, 마감일, 양식 제목, 설명 중 공백이 있습니다.");
    }

    public static FormException hasSubmittedAnswers() {
        return new FormException(HttpStatus.CONFLICT, "이미 제출된 답변이 있어 항목을 수정할 수 없습니다.");
    }

    public static FormException titleTooLong() {
        return new FormException(HttpStatus.BAD_REQUEST, "제목은 50자를 초과할 수 없습니다.");
    }

    public static FormException descriptionTooLong() {
        return new FormException(HttpStatus.BAD_REQUEST, "설명은 1000자를 초과할 수 없습니다.");
    }

    public static FormException fieldTitleTooLong() {
        return new FormException(HttpStatus.BAD_REQUEST, "항목 제목은 50자를 초과할 수 없습니다.");
    }

    public static FormException fieldDescriptionTooLong() {
        return new FormException(HttpStatus.BAD_REQUEST, "항목 설명은 200자를 초과할 수 없습니다.");
    }

    public static FormException textAnswerTooLong() {
        return new FormException(HttpStatus.BAD_REQUEST, "답변은 10000자를 초과할 수 없습니다.");
    }

    public static FormException disallowedFileExtension() {
        return new FormException(HttpStatus.BAD_REQUEST, "허용되지 않는 파일 형식입니다.");
    }

    public static FormException invalidFilePath() {
        return new FormException(HttpStatus.BAD_REQUEST, "업로드한 파일 경로가 올바르지 않습니다.");
    }

    public static FormException invalidAllowedExtension(List<String> unsupportedExtensions) {
        return new FormException(HttpStatus.BAD_REQUEST,
                "지원하지 않는 확장자가 포함되어 있습니다: " + String.join(", ", unsupportedExtensions));
    }

    public static FormException requiredAnswerMissing(String fieldTitle) {
        return new FormException(HttpStatus.BAD_REQUEST, "'" + fieldTitle + "' 항목은 필수 입력입니다.");
    }

    public static FormException cannotChangeRequiredToOptional(String fieldTitle) {
        return new FormException(HttpStatus.BAD_REQUEST, "'" + fieldTitle + "' 항목은 필수 항목에서 선택 항목으로 변경할 수 없습니다.");
    }

    public static FormException cannotDeleteAnsweredField(String fieldTitle) {
        return new FormException(HttpStatus.CONFLICT, "'" + fieldTitle + "' 항목은 제출된 답변이 있어 삭제할 수 없습니다.");
    }
}