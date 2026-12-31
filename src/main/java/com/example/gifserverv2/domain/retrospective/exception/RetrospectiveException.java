package com.example.gifserverv2.domain.retrospective.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class RetrospectiveException extends ResponseStatusException {

    public RetrospectiveException(HttpStatus status, String message) {
        super(status, message);
    }

    public static RetrospectiveException notFound() {
        return new RetrospectiveException(HttpStatus.NOT_FOUND, "활동 기록을 찾을 수 없습니다.");
    }

    public static RetrospectiveException forbidden() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "본인이 작성한 활동 기록만 수정하거나 삭제할 수 있습니다.");
    }

    public static RetrospectiveException accessDenied() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "비공개로 설정된 활동 기록입니다.");
    }

    public static RetrospectiveException draftNotFound() {
        return new RetrospectiveException(HttpStatus.NOT_FOUND, "임시 저장한 기록을 찾을 수 없습니다.");
    }

    public static RetrospectiveException blankTitle() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "게시된 기록의 제목은 비워 둘 수 없습니다.");
    }

    public static RetrospectiveException blankContent() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "게시된 기록의 내용은 비워 둘 수 없습니다.");
    }

    public static RetrospectiveException commentNotFound() {
        return new RetrospectiveException(HttpStatus.NOT_FOUND, "댓글을 찾을 수 없습니다.");
    }

    public static RetrospectiveException likeUsersForbidden() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "본인이 쓴 글의 좋아요 목록만 볼 수 있습니다.");
    }

    public static RetrospectiveException commentForbidden() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "댓글을 삭제할 권한이 없습니다.");
    }

    public static RetrospectiveException commentManageForbidden() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "신고된 댓글은 VOID 권한 계정만 관리할 수 있습니다.");
    }

    public static RetrospectiveException tooManyComments() {
        return new RetrospectiveException(HttpStatus.TOO_MANY_REQUESTS, "댓글을 너무 자주 작성하고 있습니다. 잠시 후 다시 시도해주세요.");
    }

    public static RetrospectiveException userNotFound() {
        return new RetrospectiveException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다.");
    }

    public static RetrospectiveException cannotReportOwnComment() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "본인이 작성한 댓글은 신고할 수 없습니다.");
    }

    public static RetrospectiveException cannotReportOwnRetrospective() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "본인이 작성한 활동 기록은 신고할 수 없습니다.");
    }

    public static RetrospectiveException alreadyReportedRetrospective() {
        return new RetrospectiveException(HttpStatus.CONFLICT, "이미 신고한 활동 기록입니다.");
    }

    public static RetrospectiveException reportManageForbidden() {
        return new RetrospectiveException(HttpStatus.FORBIDDEN, "신고된 활동 기록은 VOID 권한 계정만 관리할 수 있습니다.");
    }

    public static RetrospectiveException alreadyReported() {
        return new RetrospectiveException(HttpStatus.CONFLICT, "이미 신고한 댓글입니다.");
    }

    public static RetrospectiveException invalidThumbnailUrl() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "썸네일은 활동 기록 이미지 업로드로 받은 이미지 URL만 지정할 수 있습니다.");
    }

    public static RetrospectiveException cannotBookmarkOwn() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "본인이 작성한 활동 기록은 저장할 수 없습니다.");
    }

    public static RetrospectiveException emptyImage() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "이미지 파일이 비어 있습니다.");
    }

    public static RetrospectiveException imageExtensionMissing() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "이미지 파일의 확장자가 없습니다.");
    }

    public static RetrospectiveException invalidImageType() {
        return new RetrospectiveException(HttpStatus.BAD_REQUEST, "이미지는 png, jpg, jpeg, gif, webp 파일만 업로드할 수 있습니다.");
    }
}
