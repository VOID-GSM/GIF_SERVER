package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.global.file.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RetrospectiveImageServiceTest {

    private static final byte[] CONTENT = {1, 2, 3};

    @Mock FileStorageService fileStorageService;
    RetrospectiveImageService service;

    @BeforeEach
    void setUp() {
        service = new RetrospectiveImageService(fileStorageService);
    }

    private static MockMultipartFile image(String fileName, byte[] content) {
        return new MockMultipartFile("file", fileName, "application/octet-stream", content);
    }

    private void assertRejected(MockMultipartFile file, String message) {
        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> {
                    ResponseStatusException ex = (ResponseStatusException) e;
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).isEqualTo(message);
                });
        verify(fileStorageService, never()).save(any(), anyString());
    }

    @Test
    void 이미지를_retrospective_디렉터리에_저장하고_URL을_그대로_돌려준다() {
        MockMultipartFile file = image("photo.png", CONTENT);
        given(fileStorageService.save(file, "retrospective")).willReturn("/files/retrospective/uuid.png");

        assertThat(service.upload(file)).isEqualTo("/files/retrospective/uuid.png");
        verify(fileStorageService).save(file, "retrospective");
    }

    @ParameterizedTest
    @ValueSource(strings = {"photo.PNG", "photo.Jpg", "photo.jpeg", "photo.gif", "photo.webp"})
    void 허용된_확장자는_대소문자와_무관하게_저장한다(String fileName) {
        MockMultipartFile file = image(fileName, CONTENT);
        given(fileStorageService.save(eq(file), eq("retrospective"))).willReturn("/files/retrospective/uuid");

        assertThat(service.upload(file)).isEqualTo("/files/retrospective/uuid");
    }

    @Test
    void 경로가_붙은_파일명은_마지막_이름의_확장자로_판단한다() {
        MockMultipartFile file = image("dir.pdf/photo.png", CONTENT);
        given(fileStorageService.save(file, "retrospective")).willReturn("/files/retrospective/uuid.png");

        assertThat(service.upload(file)).isEqualTo("/files/retrospective/uuid.png");
    }

    @Test
    void 빈_파일은_거절한다() {
        assertRejected(image("photo.png", new byte[0]), "이미지 파일이 비어 있습니다.");
    }

    @Test
    void 파일이_null이면_빈_파일로_거절한다() {
        assertThatThrownBy(() -> service.upload(null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("이미지 파일이 비어 있습니다.");
        verify(fileStorageService, never()).save(any(), anyString());
    }

    @Test
    void 확장자가_없는_파일명은_거절한다() {
        assertRejected(image("photo", CONTENT), "이미지 파일의 확장자가 없습니다.");
    }

    @Test
    void 파일명이_비어_있으면_확장자_없음으로_거절한다() {
        assertRejected(image("", CONTENT), "이미지 파일의 확장자가 없습니다.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"doc.pdf", "icon.svg", "image.bmp", "photo.PDF", "photo.", "photo.png.exe"})
    void 허용되지_않은_형식은_거절한다(String fileName) {
        assertRejected(image(fileName, CONTENT), "이미지는 png, jpg, jpeg, gif, webp 파일만 업로드할 수 있습니다.");
    }
}
