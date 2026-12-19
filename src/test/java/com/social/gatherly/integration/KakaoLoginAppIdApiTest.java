package com.social.gatherly.integration;

import com.social.gatherly.repository.UsersRepository;
import com.social.gatherly.support.H2IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//POST /api/kakao/login 전체 흐름: KAKAO_APP_ID 가 설정된 서버는 다른 카카오 앱의 토큰을 기존 에러 형식(401 + code)으로 거부합니다.
//카카오 서버는 RestTemplate 에 붙인 MockRestServiceServer 로 대체합니다.
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "kakao.app-id=1500288",
        "kakao.token-info-uri=https://kapi.kakao.test/v1/user/access_token_info",
        "kakao.user-info-uri=https://kapi.kakao.test/v2/user/me"
})
class KakaoLoginAppIdApiTest extends H2IntegrationTest {

    private static final String TOKEN_INFO_URI = "https://kapi.kakao.test/v1/user/access_token_info";
    private static final String USER_INFO_URI = "https://kapi.kakao.test/v2/user/me";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private RestTemplate restTemplate;
    @Autowired
    private UsersRepository usersRepository;

    private MockRestServiceServer kakao;

    @BeforeEach
    void bindKakao() {
        kakao = MockRestServiceServer.bindTo(restTemplate).ignoreExpectOrder(true).build();
    }

    private void tokenInfo(long appId) {
        kakao.expect(requestTo(TOKEN_INFO_URI)).andRespond(withSuccess(
                "{\"id\":777,\"expires_in\":21599,\"app_id\":" + appId + "}", MediaType.APPLICATION_JSON));
    }

    private static String loginBody() {
        return "{\"accessToken\":\"test-kakao-access-token\"}";
    }

    @Test
    void tokenFromTheExpectedAppLogsIn() throws Exception {
        tokenInfo(1500288);
        kakao.expect(requestTo(USER_INFO_URI)).andRespond(withSuccess(
                "{\"id\":777,\"kakao_account\":{\"email\":\"kakao-match@gatherly.test\",\"profile\":{\"nickname\":\"Match\"}}}",
                MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/api/kakao/login").contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        assertThat(usersRepository.findByEmail("kakao-match@gatherly.test")).isPresent();
        kakao.verify();
    }

    @Test
    void tokenFromAnotherKakaoAppIsRejectedInTheStandardErrorFormat() throws Exception {
        tokenInfo(1501192);
        kakao.expect(ExpectedCount.never(), requestTo(USER_INFO_URI));

        mockMvc.perform(post("/api/kakao/login").contentType(MediaType.APPLICATION_JSON).content(loginBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("KAKAO_APP_MISMATCH"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        kakao.verify();
    }
}
