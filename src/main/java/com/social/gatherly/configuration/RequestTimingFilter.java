package com.social.gatherly.configuration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

//요청 하나의 전체 처리 시간 (보안 필터, multipart 읽기 포함). PerfLog 가 꺼져 있으면 아무것도 하지 않습니다.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTimingFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PerfLog.enabled() || !request.getRequestURI().startsWith("/api/event");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            PerfLog.LOG.debug("request {} {} -> {} in {} ms (Content-Length {} bytes)",
                    request.getMethod(), request.getRequestURI(), response.getStatus(),
                    PerfLog.msSince(start), request.getContentLengthLong());
        }
    }
}
