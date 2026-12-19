package com.social.gatherly.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.gatherly.dto.ErrorResponse;
import com.social.gatherly.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;

//로그인/비밀번호/회원가입 API 에 IP 별 요청 제한을 겁니다 (RateLimitSecurityConfig 에서 Spring Security 보다 먼저 등록).
//
//클라이언트 IP = request.getRemoteAddr().
//server.forward-headers-strategy=native 이면 Tomcat RemoteIpValve 가 X-Forwarded-For 를
//"믿을 수 있는 프록시(server.tomcat.remoteip.internal-proxies, 기본: 루프백/사설망)에서 온 요청" 에서만 반영하고,
//오른쪽부터 프록시 주소를 건너뛴 첫 주소를 씁니다. 그래서 클라이언트가 X-Forwarded-For 를 직접 넣어도 우회할 수 없습니다.
//(Caddy 는 기본으로 클라이언트가 보낸 X-Forwarded-For 를 버리고 실제 접속 IP 로 채웁니다.)
@Slf4j
public class LoginRateLimitFilter extends OncePerRequestFilter {

    private final LoginRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    public LoginRateLimitFilter(LoginRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<RateLimitGroup> group = RateLimitGroup.of(request.getMethod(), pathOf(request));
        if (group.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        LoginRateLimiter.Decision decision = rateLimiter.tryConsume(group.get(), request.getRemoteAddr());
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        //IP/이메일 같은 개인정보는 남기지 않습니다
        log.warn("Rate limit exceeded: group={} path={}", group.get(), pathOf(request));
        writeTooManyRequests(response, decision.retryAfterSeconds());
    }

    //servletPath + pathInfo: 디코딩/정규화된 경로 (";jsessionid=" 같은 경로 파라미터 없음)
    private static String pathOf(HttpServletRequest request) {
        String path = request.getServletPath();
        if (request.getPathInfo() != null) {
            path = (path == null ? "" : path) + request.getPathInfo();
        }
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI().substring(request.getContextPath().length());
        }
        return path;
    }

    private void writeTooManyRequests(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        HttpStatus status = HttpStatus.TOO_MANY_REQUESTS;
        ErrorCode code = ErrorCode.TOO_MANY_REQUESTS;
        response.setStatus(status.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(),
                new ErrorResponse(status.value(), code.getDefaultMessage(), LocalDateTime.now(), code.name()));
    }
}
