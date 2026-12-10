package com.social.gatherly.service;


import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.dto.AuthResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenService {

    //JWT 생성 및 검증을 담당합니다
    private final JwtTokenProvider jwtTokenProvider;
    //Refresh Token의 Redis 저장 및 관리를 담당합니다
    private final RefreshTokenService refreshTokenService;

    /**
     *
     * Access Token관 RefreshToken 생성
     * Redis에 Refresh Token 저장
     */
    public AuthResponseDto generateTokens(String email,String message) {
        //사용자 인증에 사용하는 Access Token을 생성합니다
        String accessToken = jwtTokenProvider.generateAccessToken(email);
        //장기간 인증을 유지하기 위한 Refresh Token을 생성합니다
        String refreshToken = jwtTokenProvider.generateRefreshToken(email);
        //생성된 Refresh Tokend을 Redis에 저장합니다
        refreshTokenService.saveFreshToken(email, refreshToken);
        //클라이언트에 두 토큰과 메시지를 반환합니다
        return new AuthResponseDto(
                accessToken,
                refreshToken,
                message
        );

    }

}
