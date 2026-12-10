package com.social.gatherly.service;

import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.dto.RefreshTokenRequest;
import com.social.gatherly.exception.InvalidRefreshTokenException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@RequiredArgsConstructor
@Service
public class RefreshTokenService {
    private final StringRedisTemplate redisTemplate;
    private final JwtTokenProvider jwtTokenProvider;
    private static final String REFRESH_PREFIX = "refresh:";

    /**
     * Refresh Token을 Redis에 저장
     */
    public void saveFreshToken(String email, String refreshToken) {
        //String Key - String value
        redisTemplate.opsForValue().set(
                //key
                REFRESH_PREFIX + email,
                //value
                refreshToken,
                //TTL
                Duration.ofMillis(jwtTokenProvider.getRefreshExpiration())
        );
    }



     //Redis에서 Refresh Token을 조회

    public String getRefreshToken(String email){
        return redisTemplate
                .opsForValue()
                .get(REFRESH_PREFIX + email);
    }

    //Redis에서 Refresh Token 삭제
    public void deleteRefreshToken(String email) {
        redisTemplate.delete(REFRESH_PREFIX + email);
    }

    public String refresh(RefreshTokenRequest refreshTokenRequest) {
        //Refresh Token에서 이메일 추출 (만료/위조된 토큰은 500 이 아니라 401 INVALID_REFRESH_TOKEN)
        String token = refreshTokenRequest == null ? null : refreshTokenRequest.getRefreshToken();
        String email = token == null ? null : jwtTokenProvider.getRefreshTokenSubject(token);
        if (email == null) {
            throw new InvalidRefreshTokenException("Refresh Token이 유효하지 않습니다");
        }
        //Redis에 저장된 Refresh Token 조회
        String savedRefreshToken = getRefreshToken(email);

        //Redis에 Refresh Token 없는 경우

        if(savedRefreshToken == null) {
            throw new InvalidRefreshTokenException("Refresh Token이 존제하지 않습니다");
        }
        //Refresh Token 비교
        if(!savedRefreshToken.equals(refreshTokenRequest.getRefreshToken())) {
            throw new InvalidRefreshTokenException("Refresh Token이 일치하지 않습니다");
        }
        //새로운 Access Token 발급
        return jwtTokenProvider.generateAccessToken(email);

    }

    //이미 만료된 토큰으로 로그아웃해도 오류 없이 끝냅니다 (지울 것이 없음)
    //저장된 토큰과 같을 때만 지워서, 다른 기기의 최신 로그인을 오래된 토큰으로 끊지 못하게 합니다
    public void logout(String refreshToken) {
        String email = refreshToken == null ? null : jwtTokenProvider.getRefreshTokenSubject(refreshToken);
        if (email != null && refreshToken.equals(getRefreshToken(email))) {
            deleteRefreshToken(email);
        }
    }





}
