package com.example.gifserverv2.global.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private static final String INTERNAL_ERROR_MESSAGE = "서버에서 요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.";

    GlobalExceptionHandler handler = new GlobalExceptionHandler();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/assessment/cat-chase/ranking");

    @Test
    void 없는_경로는_500이_아니라_404로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleUnexpected(
                new NoResourceFoundException(HttpMethod.GET, "api/assessment/cat-chase/ranking"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).containsEntry("status", 404);
    }

    @Test
    void 지원하지_않는_메서드는_405로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleUnexpected(
                new HttpRequestMethodNotSupportedException("DELETE"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    }

    @Test
    void 파라미터_형식이_틀리면_400으로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleTypeMismatch(
                new MethodArgumentTypeMismatchException("abc", int.class, "questionCount", null, null), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void 업로드_용량을_넘으면_413과_안내_문구로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleMaxUploadSize(
                new MaxUploadSizeExceededException(10 * 1024 * 1024), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody()).containsEntry("message", "파일은 10MB 이하만 업로드할 수 있습니다.");
    }

    @Test
    void 예상하지_못한_예외는_500으로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleUnexpected(new IllegalStateException("boom"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().get("message")).asString()
                .isEqualTo(INTERNAL_ERROR_MESSAGE)
                .doesNotContain("boom", "IllegalStateException");
    }

    @Test
    void UNIQUE_위반은_409이고_SQL과_저장값을_응답에_싣지_않는다() {
        ResponseEntity<Map<String, Object>> response = handler.handleDataIntegrity(violation(ConstraintKind.UNIQUE,
                "Duplicate entry '9f86d081' for key 'external_profile.uk_external_profile_phone_hash'"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().get("message")).asString()
                .doesNotContain("9f86d081", "external_profile", "insert into");
    }

    @Test
    void UNIQUE가_아닌_무결성_위반은_500이고_고정_문구로_응답한다() {
        ResponseEntity<Map<String, Object>> response = handler.handleDataIntegrity(violation(ConstraintKind.OTHER,
                "Cannot add or update a child row: a foreign key constraint fails (`gif`.`external_profile`)"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsEntry("message", INTERNAL_ERROR_MESSAGE);
    }

    @Test
    void 원인이_Hibernate_예외가_아닌_무결성_위반도_원문을_싣지_않는다() {
        ResponseEntity<Map<String, Object>> response = handler.handleDataIntegrity(
                new DataIntegrityViolationException("could not execute statement [insert into users ...]"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsEntry("message", INTERNAL_ERROR_MESSAGE);
    }

    @Test
    void 락을_얻지_못하면_503이다() {
        ResponseEntity<Map<String, Object>> response = handler.handleLockFailure(
                new CannotAcquireLockException("Lock wait timeout exceeded; try restarting transaction"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().get("message")).asString().doesNotContain("Lock wait timeout");
    }

    private static DataIntegrityViolationException violation(ConstraintKind kind, String dbMessage) {
        SQLException sqlException = new SQLException(dbMessage);
        return new DataIntegrityViolationException("could not execute statement [" + dbMessage + "] [insert into external_profile ...]",
                new ConstraintViolationException("could not execute statement", sqlException, "insert into external_profile ...",
                        kind, "uk_external_profile_phone_hash"));
    }
}
