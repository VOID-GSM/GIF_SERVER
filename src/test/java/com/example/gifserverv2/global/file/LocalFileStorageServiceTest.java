package com.example.gifserverv2.global.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalFileStorageServiceTest {

    private static final String BASE_URL = "https://api.gif.test/files";

    @TempDir Path tempDir;

    private Path uploadDir;
    private Path outsideFile;
    private LocalFileStorageService storage;

    @BeforeEach
    void setUp() throws IOException {
        uploadDir = Files.createDirectories(tempDir.resolve("uploads"));
        Files.createDirectories(uploadDir.resolve("form"));
        outsideFile = Files.writeString(tempDir.resolve("app.jar"), "app");
        storage = new LocalFileStorageService();
        ReflectionTestUtils.setField(storage, "uploadDir", uploadDir.toString());
        ReflectionTestUtils.setField(storage, "baseUrl", BASE_URL);
    }

    @Test
    void 업로드_디렉터리_안의_파일은_삭제한다() throws IOException {
        Path file = Files.writeString(uploadDir.resolve("form/a.png"), "a");

        storage.delete(BASE_URL + "/form/a.png");

        assertThat(file).doesNotExist();
    }

    @Test
    void 상위_디렉터리로_벗어나는_경로는_삭제하지_않는다() {
        storage.delete(BASE_URL + "/form/../../app.jar");
        storage.delete(BASE_URL + "/../app.jar");

        assertThat(outsideFile).exists();
    }

    @Test
    void 저장소_URL이_아닌_경로는_삭제하지_않는다() {
        storage.delete("../app.jar");
        storage.delete(outsideFile.toString());
        storage.delete("https://drive.google.com/file/d/abc");

        assertThat(outsideFile).exists();
    }

    @Test
    void 업로드_디렉터리_자체는_삭제하지_않는다() {
        storage.delete(BASE_URL + "/form/..");

        assertThat(uploadDir).exists();
    }

    @Test
    void SVG는_업로드할_수_없고_PNG는_업로드한다() throws IOException {
        MockMultipartFile svg = new MockMultipartFile("file", "evil.SVG", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes());
        MockMultipartFile png = new MockMultipartFile("file", "logo.png", "image/png", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> storage.save(svg, "form"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("허용되지 않는 파일 형식입니다.");
        try (var saved = Files.list(uploadDir.resolve("form"))) {
            assertThat(saved).isEmpty();
        }
        assertThat(storage.save(png, "form")).startsWith(BASE_URL + "/form/").endsWith(".png");
    }

    @Test
    void 저장소_URL_여부는_baseUrl_접두어로_판단한다() {
        assertThat(storage.isStoredFileUrl(BASE_URL + "/form/a.png")).isTrue();
        assertThat(storage.isStoredFileUrl("https://drive.google.com/file/d/abc")).isFalse();
        assertThat(storage.isStoredFileUrl(null)).isFalse();
    }
}
