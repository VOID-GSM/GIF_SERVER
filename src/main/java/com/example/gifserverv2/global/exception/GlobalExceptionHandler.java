package com.example.gifserverv2.global.exception;

import com.example.gifserverv2.domain.assessment.roadmaking.exception.RoadMakingException;
import com.example.gifserverv2.global.security.AccessDeniedCode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    // 예외 원문에는 SQL·테이블·제약 이름과 저장값(전화번호 해시 등)이 들어 있어 응답에 싣지 않고 로그에만 남긴다
    private static final String INTERNAL_ERROR_MESSAGE = "서버에서 요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.";

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException e, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, e.getMessage(), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleMessageNotReadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        log.warn("Malformed request body on {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, "요청 본문 형식이 올바르지 않습니다. (예: 날짜 형식은 yyyy-MM-ddTHH:mm:ss)", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException e, HttpServletRequest request) {
        String message = e.getBindingResult().getAllErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage())
                .orElse("요청 값이 올바르지 않습니다.");
        return buildResponse(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "요청 값 '" + e.getName() + "'의 형식이 올바르지 않습니다.", request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUploadSize(MaxUploadSizeExceededException e, HttpServletRequest request) {
        log.warn("Upload too large on {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return buildResponse(HttpStatus.PAYLOAD_TOO_LARGE, "파일은 10MB 이하만 업로드할 수 있습니다.", request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException e, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(e.getStatusCode().value());
        ResponseEntity<Map<String, Object>> response = buildResponse(status, e.getReason(), request);
        if (e instanceof ErrorCodeProvider provider) {
            response.getBody().put("code", provider.getCode());
        }
        return response;
    }

    @ExceptionHandler(RoadMakingException.class)
    public ResponseEntity<Map<String, Object>> handleRoadMaking(RoadMakingException e, HttpServletRequest request) {
        return buildResponse(e.getErrorCode().getStatus(), e.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException e, HttpServletRequest request) {
        AccessDeniedCode code = AccessDeniedCode.current();
        ResponseEntity<Map<String, Object>> response = buildResponse(HttpStatus.FORBIDDEN, code.getMessage(), request);
        response.getBody().put("code", code.name());
        return response;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException e, HttpServletRequest request) {
        if (ConstraintViolations.isUniqueViolation(e)) {
            log.warn("Unique constraint violation on {} {}: constraint={}", request.getMethod(), request.getRequestURI(),
                    ConstraintViolations.constraintName(e));
            return buildResponse(HttpStatus.CONFLICT, "이미 저장된 내용이거나 다른 요청과 겹쳤습니다. 다시 시도해 주세요.", request);
        }
        log.error("Data integrity violation on {} {}", request.getMethod(), request.getRequestURI(), e);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_MESSAGE, request);
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> handleLockFailure(PessimisticLockingFailureException e, HttpServletRequest request) {
        log.warn("Lock acquisition failed on {} {}: {}", request.getMethod(), request.getRequestURI(), e.getClass().getSimpleName());
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception e, HttpServletRequest request) {
        // 없는 경로(NoResourceFoundException), 지원하지 않는 메서드, 필수 파라미터 누락처럼 Spring MVC 가 상태 코드를 정해 둔 예외는
        // 그 상태로 응답한다. (모두 500 으로 내려가면 클라이언트가 서버 오류와 구분할 수 없다)
        if (e instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.valueOf(errorResponse.getStatusCode().value());
            log.warn("{} on {} {}: {}", status.value(), request.getMethod(), request.getRequestURI(), e.getMessage());
            return buildResponse(status, errorResponse.getBody().getDetail(), request);
        }
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), e);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_MESSAGE, request);
    }

    private ResponseEntity<Map<String, Object>> buildResponse(HttpStatus status, String message, HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }
}
