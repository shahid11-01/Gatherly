package com.social.gatherly.service;

import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.configuration.KakaoProperties;
import com.social.gatherly.dto.AuthResponseDto;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.OAuthException;
import com.social.gatherly.repository.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

//카카오 액세스 토큰이 이 환경의 카카오 앱(KAKAO_APP_ID)에서 발급됐는지 확인 (카카오 서버는 MockRestServiceServer 로 대체)
@ExtendWith(OutputCaptureExtension.class)
class KakaoAppIdCheckTest {

    private static final String TOKEN_INFO_URI = "https://kapi.kakao.test/v1/user/access_token_info";
    private static final String USER_INFO_URI = "https://kapi.kakao.test/v2/user/me";
    private static final String ACCESS_TOKEN = "test-kakao-access-token-do-not-log";
    private static final long ORIGINAL_APP_ID = 1500288L;
    private static final long TEST_APP_ID = 1501192L;

    private MockRestServiceServer kakao;
    private KakaoProperties kakaoProperties;
    private UsersRepository usersRepository;
    private TokenService tokenService;
    private KakaoAuthService service;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        kakao = MockRestServiceServer.bindTo(restTemplate).ignoreExpectOrder(true).build();

        kakaoProperties = new KakaoProperties();
        kakaoProperties.setUserInfoUri(USER_INFO_URI);
        kakaoProperties.setTokenInfoUri(TOKEN_INFO_URI);

        usersRepository = mock(UsersRepository.class);
        when(usersRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(usersRepository.saveAndFlush(any(Users.class))).thenAnswer(inv -> inv.getArgument(0));
        tokenService = mock(TokenService.class);
        when(tokenService.generateTokens(anyString(), anyString()))
                .thenAnswer(inv -> new AuthResponseDto("access", "refresh", inv.getArgument(1)));

        service = new KakaoAuthService(restTemplate, kakaoProperties, usersRepository,
                mock(JwtTokenProvider.class), mock(RefreshTokenService.class), tokenService);
    }

    private void expectTokenInfo(long appId) {
        kakao.expect(requestTo(TOKEN_INFO_URI))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + ACCESS_TOKEN))
                .andRespond(withSuccess("{\"id\":4242,\"expires_in\":21599,\"app_id\":" + appId + "}",
                        MediaType.APPLICATION_JSON));
    }

    private void expectUserInfo() {
        kakao.expect(requestTo(USER_INFO_URI))
                .andExpect(header("Authorization", "Bearer " + ACCESS_TOKEN))
                .andRespond(withSuccess("{\"id\":4242,\"kakao_account\":{\"email\":\"kakao-user@gatherly.test\","
                        + "\"profile\":{\"nickname\":\"Kakao User\"}}}", MediaType.APPLICATION_JSON));
    }

    @Test
    void matchingAppIdLogsIn() {
        kakaoProperties.setAppId(String.valueOf(ORIGINAL_APP_ID));
        expectTokenInfo(ORIGINAL_APP_ID);
        expectUserInfo();

        AuthResponseDto response = service.login(ACCESS_TOKEN);

        assertThat(response.getAccessToken()).isEqualTo("access");
        verify(usersRepository).saveAndFlush(any(Users.class));
        kakao.verify();
    }

    @Test
    void differentAppIdIsRejectedBeforeAnyUserIsLoadedOrCreated(CapturedOutput output) {
        kakaoProperties.setAppId(String.valueOf(ORIGINAL_APP_ID));
        expectTokenInfo(TEST_APP_ID);
        kakao.expect(ExpectedCount.never(), requestTo(USER_INFO_URI));

        assertThatThrownBy(() -> service.login(ACCESS_TOKEN))
                .isInstanceOf(OAuthException.class)
                .satisfies(e -> assertThat(((OAuthException) e).getErrorCode()).isEqualTo(ErrorCode.KAKAO_APP_MISMATCH));

        verifyNoInteractions(usersRepository, tokenService);
        kakao.verify();
        //거부 이유(앱 ID)는 로그에 남지만 토큰 값은 남지 않습니다
        assertThat(output).contains("issued for Kakao app " + TEST_APP_ID).doesNotContain(ACCESS_TOKEN);
    }

    @Test
    void blankAppIdSkipsTheCheck() {
        kakaoProperties.setAppId("  ");
        kakao.expect(ExpectedCount.never(), requestTo(TOKEN_INFO_URI));
        expectUserInfo();

        AuthResponseDto response = service.login(ACCESS_TOKEN);

        assertThat(response.getAccessToken()).isEqualTo("access");
        kakao.verify();
    }

    @Test
    void unsetAppIdSkipsTheCheck() {
        kakaoProperties.setAppId(null);
        kakao.expect(ExpectedCount.never(), requestTo(TOKEN_INFO_URI));
        expectUserInfo();

        service.login(ACCESS_TOKEN);

        kakao.verify();
    }

    @Test
    void tokenKakaoRejectsIsAnOAuthFailureWithoutUserLookup(CapturedOutput output) {
        kakaoProperties.setAppId(String.valueOf(ORIGINAL_APP_ID));
        kakao.expect(requestTo(TOKEN_INFO_URI)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"msg\":\"this access token does not exist\",\"code\":-401}"));

        assertThatThrownBy(() -> service.login(ACCESS_TOKEN))
                .isInstanceOf(OAuthException.class)
                .satisfies(e -> assertThat(((OAuthException) e).getErrorCode()).isEqualTo(ErrorCode.OAUTH_FAILED));

        verify(usersRepository, never()).findByEmail(anyString());
        assertThat(output).doesNotContain(ACCESS_TOKEN);
    }

    @Test
    void tokenInfoWithoutAppIdIsRejected() {
        kakaoProperties.setAppId(String.valueOf(ORIGINAL_APP_ID));
        kakao.expect(requestTo(TOKEN_INFO_URI)).andRespond(withSuccess("{\"id\":4242}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.login(ACCESS_TOKEN))
                .satisfies(e -> assertThat(((OAuthException) e).getErrorCode()).isEqualTo(ErrorCode.KAKAO_APP_MISMATCH));
    }

    @Test
    void nonNumericAppIdIsAConfigurationError() {
        kakaoProperties.setAppId("Gatherly");

        assertThatThrownBy(() -> kakaoProperties.expectedAppId())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("KAKAO_APP_ID");
    }
}
