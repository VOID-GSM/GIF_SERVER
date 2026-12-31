package com.example.gifserverv2.domain.notice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class NoticeException extends ResponseStatusException {

    public NoticeException(HttpStatus status, String message) {
        super(status, message);
    }

    public static NoticeException notFound() {
        return new NoticeException(HttpStatus.NOT_FOUND, "공지를 찾을 수 없습니다.");
    }

    public static NoticeException titleTooLong() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "제목은 100자를 초과할 수 없습니다.");
    }

    public static NoticeException contentTooLong() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "내용은 2000자를 초과할 수 없습니다.");
    }

    public static NoticeException duplicateTaggedTeacher() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "같은 선생님을 중복으로 태그할 수 없습니다.");
    }

    public static NoticeException cannotTagSelf() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "본인은 태그할 수 없습니다.");
    }

    public static NoticeException taggedTeacherNotFound() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "존재하지 않는 사용자는 태그할 수 없습니다.");
    }

    public static NoticeException conflictingTeacherTags() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "선생님 전체 태그와 개별 선생님 태그는 함께 지정할 수 없습니다.");
    }

    public static NoticeException teacherOnlyWithStudentTarget() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "선생님 전용 공지에는 대상 학년·팀을 지정할 수 없습니다.");
    }

    public static NoticeException taggedUserNotTeacher() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "선생님만 태그할 수 있습니다.");
    }

    public static NoticeException emptyImage() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "이미지 파일이 비어 있습니다.");
    }

    public static NoticeException missingImageExtension() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "이미지 파일 확장자가 없습니다.");
    }

    public static NoticeException unsupportedImageType() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "이미지는 png, jpg, jpeg, gif, webp 파일만 업로드할 수 있습니다.");
    }

    public static NoticeException invalidImageUrl() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "이 서버에 업로드한 이미지만 첨부할 수 있습니다.");
    }

    public static NoticeException duplicateImageUrl() {
        return new NoticeException(HttpStatus.BAD_REQUEST, "같은 이미지를 중복으로 첨부할 수 없습니다.");
    }
}
