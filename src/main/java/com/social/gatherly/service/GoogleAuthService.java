package com.social.gatherly.service;


import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.social.gatherly.configuration.GoogleProperties;
import com.social.gatherly.dto.AuthResponseDto;
import com.social.gatherly.dto.google.GoogleTokenResponse;
import com.social.gatherly.dto.google.GoogleUserResponse;
import com.social.gatherly.entity.Users;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.exception.OAuthException;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAuthService {
    private final GoogleProperties googleProperties;
    private final RestTemplate restTemplate;
    private final UsersRepository usersRepository;
    private final TokenService tokenService;

    //Verifier 는 한 번만 만듭니다. Google 공개키를 내부에 캐시하므로,
    //요청마다 새로 만들면 로그인할 때마다 Google 에서 공개키를 다시 받아옵니다. (thread-safe)
    private volatile GoogleIdTokenVerifier verifier;

    private GoogleIdTokenVerifier verifier() {
        GoogleIdTokenVerifier current = verifier;
        if (current == null) {
            synchronized (this) {
                if (verifier == null) {
                    verifier = new GoogleIdTokenVerifier.Builder(
                            new NetHttpTransport(), GsonFactory.getDefaultInstance())
                            .setAudience(Collections.singletonList(googleProperties.getClientId()))
                            .build();
                }
                current = verifier;
            }
        }
        return current;
    }

    public AuthResponseDto login(String idTokenString) {
        //google.client-id (GOOGLE_CLIENT_ID) 가 없으면 어떤 토큰도 audience 검사를 통과할 수 없습니다.
        //"유효하지 않은 토큰" 대신 설정 문제임을 로그에 남깁니다.
        String clientId = googleProperties.getClientId();
        if (clientId == null || clientId.isBlank()) {
            log.error("Google login is not configured: set GOOGLE_CLIENT_ID (google.client-id) to the OAuth web client ID");
            throw new OAuthException("Google 로그인이 설정되지 않았습니다");
        }
        GoogleIdTokenVerifier verifier = verifier();

        //Verify issuer + audience (= google.client-id) + expiry, then the signature
        GoogleIdToken idToken;
        try {
            idToken = verifier.verify(idTokenString);
        }catch (Exception e) {
            throw new OAuthException("Google ID 토큰 검증 실패");
        }
        if(idToken == null) {
            throw new OAuthException("유효하지 않은 Google ID 토큰입니다");
        }

        GoogleUserResponse googleUser = toGoogleUser(idToken.getPayload());
        Users user = findOrCreateUser(googleUser);
        return tokenService.generateTokens(user.getEmail(), "구글 로그인 성공했습니다");


    }


    //토큰안에서 유저 정보를 가져오기
    //계정은 이메일로 찾으므로, Google 이 인증하지 않은 이메일은 받지 않습니다
    //(인증되지 않은 이메일로 같은 이메일의 기존 계정에 로그인하는 것을 막기 위해)
    static GoogleUserResponse toGoogleUser(GoogleIdToken.Payload payload) {
        if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new OAuthException("Google 이메일이 인증되지 않았습니다");
        }
        GoogleUserResponse googleUser = new GoogleUserResponse();
        googleUser.setSub(payload.getSubject());
        googleUser.setEmail(payload.getEmail());
        googleUser.setEmailVerified(payload.getEmailVerified());
        googleUser.setName((String) payload.get("name"));
        googleUser.setPicture((String) payload.get("picture"));
        return googleUser;
    }

    private Users findOrCreateUser(GoogleUserResponse googleUser)  {
        if(googleUser.getEmail() == null) {
            throw new OAuthException("Google 이메일 정보를 가져올 수 없습니다");
        }
        String name = googleUser.getName();
        String email = googleUser.getEmail();
        String providerId = googleUser.getSub();

        Optional<Users> optionalUsers = usersRepository.findByEmail(email);
        if(optionalUsers.isPresent()) {
            Users user = optionalUsers.get();
            if(user.getProvider() != Provider.GOOGLE) {
                throw  new OAuthException("이 이메일은 " + user.getProvider() +
                        "계정으로 가입되어 있습니다");
            }
            return user;
        }
        Users user = new Users();
        user.setUserName(name);
        user.setEmail(email);
        user.setProvider(Provider.GOOGLE);
        user.setProviderId( providerId);
        user.setPassword(UUID.randomUUID().toString());
        user.setRole(Role.USER);
        try {
            return usersRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            //같은 계정으로 동시에 처음 로그인하면 둘 다 "없음"을 보고 저장을 시도합니다. 먼저 저장된 계정을 씁니다.
            Users existing = usersRepository.findByEmail(email).orElseThrow(() -> e);
            if (existing.getProvider() != Provider.GOOGLE) {
                throw new OAuthException("이 이메일은 " + existing.getProvider() + "계정으로 가입되어 있습니다");
            }
            return existing;
        }

    }




}
