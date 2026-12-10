package com.social.gatherly.configuration;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;

import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.function.Function;

@Component
public class JwtTokenProvider {
    //application.properties에서 JWT secret Key를 가져옵니다.
    @Value("${jwt.secret}")
    private String secretKey;
    //Access Token 만료 시간
    @Value("${jwt.expiration}")
    private long expirationTime;

    //Refresh Token 만료 시간
    @Value("${jwt.refresh-expiration}")
    private long refreshTokenExpiration;

    private static final String TOKEN_TYPE_CLAIM = "typ";
    private static final String REFRESH_TYPE = "refresh";

    //서명 키는 한 번만 만듭니다 (이전에는 요청마다 두 번씩 새로 만들었습니다)
    private volatile Key signInKey;


    //AccessToken 생성
    public String generateAccessToken(String email) {
        return  generateToken(email,expirationTime);
    }

    //RefreshToken 생성: typ=refresh 클레임을 넣어 Access Token 자리(Authorization 헤더)에서는 쓸 수 없게 합니다
    public String generateRefreshToken(String email) {
        Date now = new Date();
        return Jwts.builder()
                .setSubject(email)
                .claim(TOKEN_TYPE_CLAIM, REFRESH_TYPE)
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + refreshTokenExpiration))
                .signWith(getSignInKey())
                .compact();
    }

    //요청 인증용: 서명/만료를 한 번만 검사하고 이메일(subject)을 돌려줍니다.
    //유효하지 않거나 Refresh Token 이면 null.
    public String getAccessTokenSubject(String token) {
        try {
            Claims claims = getAllClaimsFromToken(token);
            if (REFRESH_TYPE.equals(claims.get(TOKEN_TYPE_CLAIM, String.class))) {
                return null;
            }
            return claims.getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    //Refresh/로그아웃용: 서명/만료가 유효하면 이메일, 아니면 null (예외로 500 이 나지 않도록)
    public String getRefreshTokenSubject(String token) {
        try {
            return getAllClaimsFromToken(token).getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }


    //공통 JWT 생성 메서드
    public String generateToken(String subject, long expirationTime) {
        Date now = new Date(); //현재 시간
        Date expiryDate = new Date(now.getTime() + expirationTime); //만료 시간

        //jwt 생성
        return Jwts.builder()
                .setSubject(subject)
                .setIssuedAt(now)
                .setExpiration(expiryDate)
                .signWith(getSignInKey())
                .compact();
    }

    //JWT에서 email 추줄
    public String getEmailFromToken(String token) {
        return getClaimFromToken(token, Claims::getSubject);
    }


    //토큰(JWT) 검증
    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().
                    setSigningKey(getSignInKey())
                    .build()
                    .parseClaimsJws(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    //Refresh Token
    public long getRefreshExpiration() {
        return  refreshTokenExpiration;
    }

    private <T> T getClaimFromToken(String token, Function<Claims,T> claimsResolver) {
        final Claims claims = getAllClaimsFromToken(token);
        return claimsResolver.apply(claims);
    }

    // 전체 Claims 가져오기
    private Claims getAllClaimsFromToken(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSignInKey())
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    private Key getSignInKey() {
        Key key = signInKey;
        if (key == null) {
            key = Keys.hmacShaKeyFor(secretKey.getBytes(StandardCharsets.UTF_8));
            signInKey = key;
        }
        return key;
    }


    private boolean isTokenExpired(String token) {
        final Date expiration = getClaimFromToken(token, Claims::getExpiration);
        return expiration.before(new Date());
    }


}
