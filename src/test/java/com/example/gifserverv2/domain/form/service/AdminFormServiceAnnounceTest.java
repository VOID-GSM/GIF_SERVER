package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AdminFormServiceAnnounceTest {

    @Mock QueryFormService queryFormService;
    @Mock UserRepository userRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @InjectMocks AdminFormService adminFormService;

    @Test
    void 양식_등록_알림은_커밋_후_전송_이벤트로_발행한다() {
        Form form = Form.builder()
                .id(7L)
                .title("1학기 중간 회고")
                .deadline(LocalDateTime.now().plusDays(3))
                .createdAt(LocalDateTime.now())
                .build();
        given(queryFormService.getFormOrThrow(7L)).willReturn(form);
        given(userRepository.findAllStudentIds()).willReturn(List.of(1L, 2L));

        adminFormService.announceForm(7L);

        verify(eventPublisher).publishEvent(new PushAfterCommitEvent(
                List.of(1L, 2L),
                PushMessageTemplate.FORM_ANNOUNCED,
                "'1학기 중간 회고' 양식이 등록되었습니다. 기간 내에 작성해 주세요.",
                "/form/7/submit",
                "form-announced-7"
        ));
    }
}
