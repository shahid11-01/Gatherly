package com.social.gatherly.service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.social.gatherly.configuration.GoogleProperties;
import com.social.gatherly.dto.google.GoogleUserResponse;
import com.social.gatherly.exception.OAuthException;
import com.social.gatherly.repository.UsersRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

//Google ID 토큰: audience(= google.client-id) 확인, 설정 누락, 인증되지 않은 이메일
//(GoogleIdTokenVerifier 는 issuer/audience/만료를 먼저 보고, 통과한 토큰만 Google 공개키로 서명을 확인합니다.
// 아래 토큰들은 그 앞에서 거부되므로 네트워크를 쓰지 않습니다)
class GoogleIdTokenCheckTest {

    private static final String CLIENT_ID = "1234567890-expected.apps.googleusercontent.com";

    private final UsersRepository usersRepository = mock(UsersRepository.class);
    private final TokenService tokenService = mock(TokenService.class);

    private GoogleAuthService service(String clientId) {
        GoogleProperties properties = new GoogleProperties();
        properties.setClientId(clientId);
        return new GoogleAuthService(properties, mock(RestTemplate.class), usersRepository, tokenService);
    }

    //서명은 가짜 (audience/issuer 검사에서 먼저 거부되므로 서명 확인까지 가지 않습니다)
    private static String idToken(String audience, String issuer) {
        long now = System.currentTimeMillis() / 1000;
        String header = "{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"test\"}";
        String payload = "{\"iss\":\"" + issuer + "\",\"aud\":\"" + audience + "\",\"sub\":\"1001\","
                + "\"email\":\"google-user@gatherly.test\",\"email_verified\":true,"
                + "\"iat\":" + now + ",\"exp\":" + (now + 3600) + "}";
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString(header.getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString("not-a-real-signature".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void tokenForAnotherClientIdIsRejected() {
        String token = idToken("9999999999-other-app.apps.googleusercontent.com", "https://accounts.google.com");

        assertThatThrownBy(() -> service(CLIENT_ID).login(token)).isInstanceOf(OAuthException.class);
        verifyNoInteractions(usersRepository, tokenService);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        String token = idToken(CLIENT_ID, "https://evil.example.com");

        assertThatThrownBy(() -> service(CLIENT_ID).login(token)).isInstanceOf(OAuthException.class);
        verifyNoInteractions(usersRepository, tokenService);
    }

    @Test
    void missingClientIdIsRejectedAsNotConfigured() {
        String token = idToken(CLIENT_ID, "https://accounts.google.com");

        assertThatThrownBy(() -> service("").login(token))
                .isInstanceOf(OAuthException.class)
                .hasMessageContaining("설정");
        assertThatThrownBy(() -> service(null).login(token)).isInstanceOf(OAuthException.class);
        verifyNoInteractions(usersRepository, tokenService);
    }

    @Test
    void unverifiedEmailIsRejected() {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject("1001");
        payload.setEmail("unverified@gatherly.test");
        payload.setEmailVerified(false);

        assertThatThrownBy(() -> GoogleAuthService.toGoogleUser(payload)).isInstanceOf(OAuthException.class);

        payload.setEmailVerified(null);
        assertThatThrownBy(() -> GoogleAuthService.toGoogleUser(payload)).isInstanceOf(OAuthException.class);
    }

    @Test
    void verifiedEmailIsAccepted() {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject("1001");
        payload.setEmail("verified@gatherly.test");
        payload.setEmailVerified(true);
        payload.set("name", "Verified User");

        GoogleUserResponse user = GoogleAuthService.toGoogleUser(payload);

        assertThat(user.getEmail()).isEqualTo("verified@gatherly.test");
        assertThat(user.getSub()).isEqualTo("1001");
        assertThat(user.getName()).isEqualTo("Verified User");
    }
}
