package com.example.gifserverv2.domain.inquiry.service;

import com.example.gifserverv2.domain.inquiry.entity.Inquiry;
import com.example.gifserverv2.domain.inquiry.repository.InquiryRepository;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({InquiryWriterService.class, AdminInquiryService.class})
class InquiryRequestHandlingTest {

    @Autowired InquiryWriterService inquiryWriterService;
    @Autowired AdminInquiryService adminInquiryService;
    @Autowired InquiryRepository inquiryRepository;
    @Autowired UserRepository userRepository;
    @MockitoBean PushSenderService pushSenderService;

    private Long authorId;
    private Long inquiryId;

    @BeforeEach
    void setUp() {
        authorId = userRepository.save(new UserEntity("s@gsm.hs.kr", "학생", "2101", Role.USER)).getId();
        UserEntity voidUser = new UserEntity("void@gsm.hs.kr", "보이드", null, Role.ADMIN);
        voidUser.updateAdminAdditionalInfo(AdminRole.VOID, "보이드", null, false);
        userRepository.save(voidUser);
        inquiryId = inquiryRepository.save(Inquiry.builder()
                .title("원래 제목").content("원래 내용").createdByUserId(authorId).build()).getId();
    }

    @Test
    void 문의_수정에서_생략한_제목과_내용은_유지된다() {
        inquiryWriterService.update(authorId, inquiryId, null, "바뀐 내용", null, null, null, false);
        inquiryWriterService.update(authorId, inquiryId, "바뀐 제목", null, null, null, null, false);

        Inquiry saved = inquiryRepository.findById(inquiryId).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("바뀐 제목");
        assertThat(saved.getContent()).isEqualTo("바뀐 내용");
    }

    @Test
    void 전체_문의_목록을_없는_필드로_정렬하면_400이다() {
        assertThatThrownBy(() -> adminInquiryService.getAllInquiries("void@gsm.hs.kr", PageRequest.of(0, 10, Sort.by("password"))))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void 허용한_필드로는_정렬할_수_있다() {
        assertThat(adminInquiryService.getAllInquiries("void@gsm.hs.kr", PageRequest.of(0, 10, Sort.by("status", "createdAt")))
                .getContent()).hasSize(1);
    }
}
