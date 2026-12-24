package com.example.gifserverv2.global.file;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

/**
 * 업로드 파일은 API 와 같은 오리진의 /files/** 에서 서빙된다. 이미 올라간 svg 를 열어도 안의 스크립트가 돌지 않도록
 * 샌드박스로 막고 내려받게 한다. (#371)
 */
@Component
public class UploadedFileHeaderFilter extends OncePerRequestFilter {

    private static final String FILES_PATH = "/files/";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + FILES_PATH);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (request.getRequestURI().toLowerCase(Locale.ROOT).endsWith(".svg")) {
            response.setHeader("Content-Security-Policy", "sandbox");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment");
        }
        filterChain.doFilter(request, response);
    }
}
