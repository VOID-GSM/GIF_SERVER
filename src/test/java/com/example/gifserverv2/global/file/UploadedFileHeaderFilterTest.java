package com.example.gifserverv2.global.file;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class UploadedFileHeaderFilterTest {

    private final UploadedFileHeaderFilter filter = new UploadedFileHeaderFilter();

    @Test
    void 이미_올라간_SVG는_샌드박스로_막고_내려받게_한다() throws Exception {
        MockHttpServletResponse response = filter("/files/form/abc.SVG");

        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(response.getHeader(HttpHeaders.CONTENT_DISPOSITION)).isEqualTo("attachment");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void 다른_업로드_파일은_형식_추측만_막고_그대로_연다() throws Exception {
        MockHttpServletResponse response = filter("/files/form/report.pdf");

        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader(HttpHeaders.CONTENT_DISPOSITION)).isNull();
    }

    @Test
    void 업로드_파일이_아닌_경로는_건드리지_않는다() throws Exception {
        MockHttpServletResponse response = filter("/api/project/1.svg");

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(response.getHeader("X-Content-Type-Options")).isNull();
    }

    private MockHttpServletResponse filter(String uri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
