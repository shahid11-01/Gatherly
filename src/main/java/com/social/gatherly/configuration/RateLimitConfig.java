package com.social.gatherly.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

//요청 제한 필터를 Spring Security 필터 체인보다 바로 앞에 등록합니다.
//(인증이 필요한 비밀번호 API 도, 토큰 검사나 BCrypt 비교 전에 먼저 막습니다)
@Configuration
public class RateLimitConfig {

    @Bean
    public LoginRateLimiter loginRateLimiter(RateLimitProperties properties) {
        return new LoginRateLimiter(properties);
    }

    @Bean
    public FilterRegistrationBean<LoginRateLimitFilter> loginRateLimitFilter(LoginRateLimiter rateLimiter,
                                                                             ObjectMapper objectMapper) {
        FilterRegistrationBean<LoginRateLimitFilter> registration =
                new FilterRegistrationBean<>(new LoginRateLimitFilter(rateLimiter, objectMapper));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 1);
        return registration;
    }
}
