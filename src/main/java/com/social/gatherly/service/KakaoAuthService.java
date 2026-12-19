package com.social.gatherly.service;


import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.configuration.KakaoProperties;
import com.social.gatherly.dto.AuthResponseDto;
import com.social.gatherly.dto.kakao.KakaoTokenInfoResponse;
import com.social.gatherly.dto.kakao.KakaoTokenResponse;
import com.social.gatherly.dto.kakao.KakaoUserResponse;
import com.social.gatherly.entity.Users;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.exception.OAuthException;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;
import java.util.UUID;



@Slf4j
@Service
@RequiredArgsConstructor
public class KakaoAuthService {
    //외부 API와 통신하기 위한 객체입니다
    private final RestTemplate restTemplate;
    private final KakaoProperties kakaoProperties;
    private  final UsersRepository usersRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final TokenService tokenService;

    public AuthResponseDto login(String accessToken){
            verifyAppId(accessToken);
            KakaoUserResponse kakaoUser = getUserInfo(accessToken);
            Users user = findOrCreateUser(kakaoUser);
            return tokenService.generateTokens(user.getEmail(), "카카오 로그인 성공했어요");
    }




    //토큰을 발급한 카카오 앱이 이 환경의 앱(KAKAO_APP_ID)인지 확인합니다.
    //카카오 유저 ID 는 앱마다 다르므로, 다른 앱(예: TEST 앱)의 토큰으로 로그인하면 다른 ID 가 섞입니다.
    //KAKAO_APP_ID 가 비어 있으면 건너뜁니다 (로컬 개발). 토큰 값은 로그에 남기지 않습니다.
    private void verifyAppId(String accessToken) {
        Long expectedAppId = kakaoProperties.expectedAppId();
        if (expectedAppId == null) {
            return;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        KakaoTokenInfoResponse tokenInfo;
        try {
            tokenInfo = restTemplate.exchange(
                    kakaoProperties.getTokenInfoUri(),
                    HttpMethod.GET,
                    request,
                    KakaoTokenInfoResponse.class
            ).getBody();
        } catch (org.springframework.web.client.RestClientException e) {
            // invalid/expired access token, or Kakao unreachable
            throw new OAuthException("카카오 액세스 토큰 검증 실패");
        }
        Long actualAppId = tokenInfo != null ? tokenInfo.getAppId() : null;
        if (!expectedAppId.equals(actualAppId)) {
            log.warn("Kakao login rejected: token was issued for Kakao app {}, expected app {}", actualAppId, expectedAppId);
            throw new OAuthException(ErrorCode.KAKAO_APP_MISMATCH);
        }
    }

    //유저 정보를 가져오기
    private KakaoUserResponse getUserInfo(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<KakaoUserResponse> response;
        try {
            response = restTemplate.exchange(
                    kakaoProperties.getUserInfoUri(),
                    HttpMethod.GET,
                    request,
                    KakaoUserResponse.class
            );
        } catch (org.springframework.web.client.RestClientException e) {
            // invalid/expired access token, or Kakao unreachable
            throw new OAuthException("카카오 액세스 토큰 검증 실패");
        }
        KakaoUserResponse body = response.getBody();
        if (body == null || body.getKakaoAccount() == null) {
            throw new OAuthException("카카오 사용자 정보를 가져올 수 없습니다");
        }
        return body;
    }

    private Users findOrCreateUser(KakaoUserResponse kakaoUser) {
        String email = kakaoUser.getKakaoAccount().getEmail();
        if (email == null || email.isBlank()) {
            // account_email consent item is not enabled/agreed in the Kakao app settings
            throw new OAuthException(ErrorCode.KAKAO_EMAIL_REQUIRED);
        }

        String nickname = kakaoUser.getKakaoAccount().getProfile() != null
                ? kakaoUser.getKakaoAccount().getProfile().getNickname()
                : email;

        String providerId = String.valueOf(kakaoUser.getId());

        Optional<Users> optionalUsers = usersRepository.findByEmail(email);
        if(optionalUsers.isPresent()) {
            Users user = optionalUsers.get();
            if(user.getProvider() != Provider.KAKAO) {
                throw new OAuthException(
                        "이 이메일" + user.getProvider() +
                            "의미 존재합니다"
                );
            }
            return user;
        }
        Users user = new Users();
        user.setUserName(nickname);
        user.setEmail(email);
        user.setProvider(Provider.KAKAO);
        user.setProviderId(providerId);
        user.setPassword(UUID.randomUUID().toString());
        user.setRole(Role.USER);
        try {
            return usersRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            //같은 계정으로 동시에 처음 로그인하면 둘 다 "없음"을 보고 저장을 시도합니다. 먼저 저장된 계정을 씁니다.
            Users existing = usersRepository.findByEmail(email).orElseThrow(() -> e);
            if (existing.getProvider() != Provider.KAKAO) {
                throw new OAuthException("이 이메일" + existing.getProvider() + "의미 존재합니다");
            }
            return existing;
        }
    }







}
