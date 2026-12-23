package com.example.gifserverv2.global.exception;

import com.example.gifserverv2.domain.assessment.catchase.dto.request.SubmitCatChaseJudgmentsRequest;
import com.example.gifserverv2.domain.auth.dto.request.UpdateCurrentUserRequest;
import com.example.gifserverv2.domain.form.dto.request.CreateFormRequest;
import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitAnswerRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitRequest;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.inquiry.dto.request.UpdateInquiryRequest;
import com.example.gifserverv2.domain.project.dto.request.CreateProjectLinkRequest;
import com.example.gifserverv2.domain.project.dto.request.UpdateProjectRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 검증 어노테이션이 없어 DB 제약에서 500 이 나던 요청들이 400 으로 막히는지 확인한다(#369).
 */
class RequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void 프로젝트_링크는_제목과_주소가_필요하고_길이를_넘으면_안_된다() {
        assertThat(messages(new CreateProjectLinkRequest(null, "https://a.com"))).contains("링크 제목은 필수입니다.");
        assertThat(messages(new CreateProjectLinkRequest("가".repeat(51), "https://a.com"))).contains("링크 제목은 50자 이하여야 합니다.");
        assertThat(messages(new CreateProjectLinkRequest("GitHub", "https://a.com/" + "a".repeat(500))))
                .contains("링크 주소는 500자 이하여야 합니다.");
        assertThat(messages(new CreateProjectLinkRequest("GitHub", "https://a.com"))).isEmpty();
    }

    @Test
    void 프로젝트_수정은_이름을_비우거나_길이를_넘길_수_없고_생략은_허용한다() {
        assertThat(messages(updateProject(" ", null))).contains("프로젝트 이름은 비워 둘 수 없습니다.");
        assertThat(messages(updateProject("가".repeat(21), null))).contains("프로젝트 이름은 20자 이하여야 합니다.");
        assertThat(messages(updateProject(null, "가".repeat(501)))).contains("설명은 500자 이하여야 합니다.");
        assertThat(messages(updateProject(null, ""))).isEmpty();
    }

    @Test
    void 양식_생성은_제목_마감일_항목_제목_유형이_필요하다() {
        CreateFormRequest.FieldRequest noTitle = new CreateFormRequest.FieldRequest(null, null, FormField.FieldType.TEXT, 0, null, false);
        CreateFormRequest.FieldRequest noType = new CreateFormRequest.FieldRequest("항목", "가".repeat(201), null, 0, null, false);

        assertThat(messages(new CreateFormRequest(null, null, Arrays.asList(noTitle, noType, null))))
                .contains("양식 제목은 필수입니다.", "마감 일시는 필수입니다.", "항목 제목은 필수입니다.", "항목 유형은 필수입니다.",
                        "항목 설명은 200자를 초과할 수 없습니다.", "항목은 비워 둘 수 없습니다.");
        assertThat(messages(new CreateFormRequest("가".repeat(51), LocalDateTime.now(), List.of())))
                .contains("제목은 50자를 초과할 수 없습니다.");
        assertThat(messages(new CreateFormRequest("", LocalDateTime.now(), null))).isEmpty();
    }

    @Test
    void 양식_제출은_답변_목록과_항목_ID와_일정_값이_필요하다() {
        assertThat(messages(new SubmitFormRequest(null, null, null)))
                .contains("양식 ID는 필수입니다.", "프로젝트 ID는 필수입니다.", "답변 목록은 필수입니다.");

        SubmitFormRequest.CalendarEventRequest noStart = new SubmitFormRequest.CalendarEventRequest(null, null, "2026-11-07", null);
        SubmitFormRequest.AnswerRequest answer = new SubmitFormRequest.AnswerRequest(null, "가".repeat(10001),
                Arrays.asList(noStart, null), null, null);
        assertThat(messages(new SubmitFormRequest(1L, 1L, Arrays.asList(answer, null))))
                .contains("항목 ID는 필수입니다.", "답변은 10000자를 초과할 수 없습니다.", "일정 이름은 필수입니다.",
                        "시작일은 필수입니다.", "일정은 비워 둘 수 없습니다.", "답변은 비워 둘 수 없습니다.");
        assertThat(messages(new SubmitFormRequest(1L, 1L, List.of()))).isEmpty();
    }

    @Test
    void 제출_수정은_제출_ID와_답변_목록과_일정_값이_필요하다() {
        assertThat(messages(new UpdateSubmitRequest(null, null))).contains("제출 ID는 필수입니다.", "답변 목록은 필수입니다.");

        UpdateSubmitRequest.CalendarEventRequest noEnd = new UpdateSubmitRequest.CalendarEventRequest("기획", LocalDate.now(), null, null);
        UpdateSubmitAnswerRequest answer = new UpdateSubmitAnswerRequest(null, null, Arrays.asList(noEnd, null), null, null,
                "a".repeat(256));
        assertThat(messages(new UpdateSubmitRequest(1L, List.of(answer))))
                .contains("항목 ID는 필수입니다.", "종료일은 필수입니다.", "일정은 비워 둘 수 없습니다.", "파일명은 255자 이하여야 합니다.");
    }

    @Test
    void 문의_수정은_생략은_허용하고_비우거나_길이를_넘길_수_없다() {
        assertThat(messages(new UpdateInquiryRequest(null, null, null))).isEmpty();
        assertThat(messages(new UpdateInquiryRequest(" ", "", null))).contains("제목은 비워 둘 수 없습니다.", "내용은 비워 둘 수 없습니다.");
        assertThat(messages(new UpdateInquiryRequest("가".repeat(101), "가".repeat(1001), null)))
                .contains("제목은 최대 100자까지 입력 가능합니다.", "내용은 최대 1000자까지 입력 가능합니다.");
    }

    @Test
    void 내_정보_수정은_이름_50자_학번_10자를_넘길_수_없다() {
        assertThat(messages(new UpdateCurrentUserRequest("가".repeat(51), "12345678901", null, null, null)))
                .contains("이름은 50자 이하여야 합니다.", "학번은 10자 이하여야 합니다.");
        assertThat(messages(new UpdateCurrentUserRequest("홍길동", "2101", null, null, null))).isEmpty();
    }

    @Test
    void 고양이_술래잡기_판단_목록에_null이_있으면_안_된다() {
        assertThat(messages(new SubmitCatChaseJudgmentsRequest(Arrays.asList((SubmitCatChaseJudgmentsRequest.JudgmentItem) null))))
                .contains("판단은 비워 둘 수 없습니다.");
    }

    private static UpdateProjectRequest updateProject(String name, String description) {
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName(name);
        request.setDescription(description);
        return request;
    }

    private static Set<String> messages(Object request) {
        Set<ConstraintViolation<Object>> violations = validator.validate(request);
        return violations.stream().map(ConstraintViolation::getMessage).collect(Collectors.toSet());
    }
}
