package com.social.gatherly.integration;

import com.social.gatherly.support.H2IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//로그인/비밀번호 API 요청 제한 전체 흐름: 한도를 넘으면 429 + 기존 에러 형식(code TOO_MANY_REQUESTS) + Retry-After.
//클라이언트 IP 는 request.getRemoteAddr() (운영에서는 Tomcat RemoteIpValve 가 믿을 수 있는 프록시의 X-Forwarded-For 만 반영)
//이므로, 클라이언트가 직접 넣은 X-Forwarded-For 로는 한도를 피할 수 없습니다.
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "rate-limit.enabled=true",
        "rate-limit.login.capacity=3",
        "rate-limit.login.period=1m",
        "rate-limit.password.capacity=2",
        "rate-limit.password.period=1m"
})
class LoginRateLimitApiTest extends H2IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private static MockHttpServletRequestBuilder signin(String ip) {
        return post("/api/auth/signin")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nobody@example.test\",\"password\":\"wrong-password\"}")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                });
    }

    @Test
    void loginIsLimitedPerIpWith429RetryAfterAndErrorCode() throws Exception {
        String ip = "203.0.113.10";
        for (int i = 0; i < 3; i++) {
            //잘못된 로그인도 시도 횟수에 들어갑니다 (무차별 대입 방지)
            mockMvc.perform(signin(ip)).andExpect(status().isUnauthorized());
        }

        mockMvc.perform(signin(ip))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("[1-9][0-9]*")))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        //클라이언트가 보낸 X-Forwarded-For 는 무시됩니다
        mockMvc.perform(signin(ip).header("X-Forwarded-For", "198.51.100.77"))
                .andExpect(status().isTooManyRequests());

        //다른 IP 는 영향을 받지 않습니다
        mockMvc.perform(signin("203.0.113.11")).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordEndpointsAreLimitedBeforeAuthentication() throws Exception {
        String ip = "203.0.113.20";
        //verify + changePassword 가 같은 그룹(한도 2)을 나눠 씁니다. 토큰이 없으니 통과한 요청은 401/403
        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"x\"}")
                        .with(r -> { r.setRemoteAddr(ip); return r; }))
                .andExpect(status().is4xxClientError())
                .andExpect(header().doesNotExist("Retry-After"));
        mockMvc.perform(post("/api/auth/changePassword")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(r -> { r.setRemoteAddr(ip); return r; }))
                .andExpect(status().is4xxClientError())
                .andExpect(header().doesNotExist("Retry-After"));
        mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"x\"}")
                        .with(r -> { r.setRemoteAddr(ip); return r; }))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }
}
