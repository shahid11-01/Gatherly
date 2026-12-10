package com.social.gatherly.service;

import com.social.gatherly.configuration.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAndAuthCacheTest {

    private static JwtTokenProvider provider() {
        JwtTokenProvider provider = new JwtTokenProvider();
        //테스트 전용 임의 키 (실제 키 아님)
        ReflectionTestUtils.setField(provider, "secretKey", "test-only-secret-key-0123456789-abcdefghijklmnop");
        ReflectionTestUtils.setField(provider, "expirationTime", 60_000L);
        ReflectionTestUtils.setField(provider, "refreshTokenExpiration", 120_000L);
        return provider;
    }

    @Test
    void refreshToken_cannotBeUsedAsAccessToken_butStillWorksForRefresh() {
        JwtTokenProvider provider = provider();
        String access = provider.generateAccessToken("a@test.com");
        String refresh = provider.generateRefreshToken("a@test.com");

        assertThat(provider.getAccessTokenSubject(access)).isEqualTo("a@test.com");
        assertThat(provider.getAccessTokenSubject(refresh)).isNull();
        assertThat(provider.getRefreshTokenSubject(refresh)).isEqualTo("a@test.com");
    }

    @Test
    void invalidOrExpiredTokens_returnNull_insteadOfThrowing() {
        JwtTokenProvider provider = provider();
        String expired = provider.generateToken("a@test.com", -1_000L);

        assertThat(provider.getAccessTokenSubject("not-a-jwt")).isNull();
        assertThat(provider.getAccessTokenSubject(expired)).isNull();
        assertThat(provider.getRefreshTokenSubject(expired)).isNull();
        assertThat(provider.getRefreshTokenSubject("")).isNull();
    }

    @Test
    void authCache_returnsCachedUser_untilEvicted() {
        AuthUserCache cache = new AuthUserCache();
        UserDetails admin = new User("a@test.com", "", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        cache.put("a@test.com", admin);
        assertThat(cache.get("A@test.com ")).isSameAs(admin);

        //트랜잭션 밖에서는 바로 비웁니다
        cache.evictAfterCommit("a@test.com");
        assertThat(cache.get("a@test.com")).isNull();
    }
}
