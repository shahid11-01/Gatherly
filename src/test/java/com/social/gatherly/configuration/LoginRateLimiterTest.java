package com.social.gatherly.configuration;

import io.github.bucket4j.TimeMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//LoginRateLimiter 단위 테스트: 시간을 직접 움직이는 TimeMeter 로 토큰 버킷 동작을 확인합니다.
class LoginRateLimiterTest {

    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);
    private final TimeMeter clock = new TimeMeter() {
        @Override
        public long currentTimeNanos() {
            return nanos.get();
        }

        @Override
        public boolean isWallClockBased() {
            return false;
        }
    };

    private RateLimitProperties properties;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties(); //기본값: login 10/분, password 5/분, signup 5/분
    }

    private LoginRateLimiter limiter() {
        return new LoginRateLimiter(properties, clock);
    }

    private void advance(Duration d) {
        nanos.addAndGet(d.toNanos());
    }

    @Test
    void defaultsAreTenLoginsAndFivePasswordAttemptsPerMinute() {
        assertThat(properties.getLogin().getCapacity()).isEqualTo(10);
        assertThat(properties.getLogin().getPeriod()).isEqualTo(Duration.ofMinutes(1));
        assertThat(properties.getPassword().getCapacity()).isEqualTo(5);
        assertThat(properties.getSignup().getCapacity()).isEqualTo(5);
    }

    @Test
    void allowsCapacityThenRejectsWithRetryAfter() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).as("attempt %d", i + 1).isTrue();
        }
        LoginRateLimiter.Decision rejected = limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4");
        assertThat(rejected.allowed()).isFalse();
        //10/분 그리디 리필: 6초마다 한 번 다시 허용
        assertThat(rejected.retryAfterSeconds()).isBetween(1L, 6L);
    }

    @Test
    void passwordGroupAllowsFive() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryConsume(RateLimitGroup.PASSWORD, "1.2.3.4").allowed()).isTrue();
        }
        assertThat(limiter.tryConsume(RateLimitGroup.PASSWORD, "1.2.3.4").allowed()).isFalse();
    }

    @Test
    void differentIpsAndGroupsHaveSeparateBuckets() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 10; i++) {
            limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4");
        }
        assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isFalse();
        assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "5.6.7.8").allowed()).isTrue();
        assertThat(limiter.tryConsume(RateLimitGroup.PASSWORD, "1.2.3.4").allowed()).isTrue();
        assertThat(limiter.tryConsume(RateLimitGroup.SIGNUP, "1.2.3.4").allowed()).isTrue();
    }

    @Test
    void refillsOverTime() {
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 10; i++) {
            limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4");
        }
        assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isFalse();

        advance(Duration.ofSeconds(6));
        assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isTrue();
        assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isFalse();

        advance(Duration.ofMinutes(1));
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isTrue();
        }
    }

    @Test
    void retryAfterMatchesConfiguredPeriod() {
        properties.setPassword(new RateLimitProperties.Limit(1, Duration.ofMinutes(10)));
        LoginRateLimiter limiter = limiter();
        assertThat(limiter.tryConsume(RateLimitGroup.PASSWORD, "1.2.3.4").allowed()).isTrue();
        LoginRateLimiter.Decision rejected = limiter.tryConsume(RateLimitGroup.PASSWORD, "1.2.3.4");
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterSeconds()).isEqualTo(TimeUnit.MINUTES.toSeconds(10));
    }

    @Test
    void disabledAllowsEverything() {
        properties.setEnabled(false);
        LoginRateLimiter limiter = limiter();
        for (int i = 0; i < 100; i++) {
            assertThat(limiter.tryConsume(RateLimitGroup.LOGIN, "1.2.3.4").allowed()).isTrue();
        }
    }

    @Test
    void invalidConfigurationFailsAtStartup() {
        properties.setLogin(new RateLimitProperties.Limit(0, Duration.ofMinutes(1)));
        assertThatThrownBy(this::limiter).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rate-limit.login");
    }

    @Test
    void endpointsMapToGroups() {
        assertThat(RateLimitGroup.of("POST", "/api/auth/signin")).contains(RateLimitGroup.LOGIN);
        assertThat(RateLimitGroup.of("POST", "/api/kakao/login")).contains(RateLimitGroup.LOGIN);
        assertThat(RateLimitGroup.of("POST", "/api/google/login")).contains(RateLimitGroup.LOGIN);
        assertThat(RateLimitGroup.of("POST", "/api/auth/changePassword")).contains(RateLimitGroup.PASSWORD);
        assertThat(RateLimitGroup.of("POST", "/api/auth/verify")).contains(RateLimitGroup.PASSWORD);
        assertThat(RateLimitGroup.of("POST", "/api/auth/signup")).contains(RateLimitGroup.SIGNUP);
        assertThat(RateLimitGroup.of("post", "/api/auth/signin/")).contains(RateLimitGroup.LOGIN);

        assertThat(RateLimitGroup.of("GET", "/api/auth/signin")).isEmpty();
        assertThat(RateLimitGroup.of("POST", "/api/auth/refresh")).isEmpty();
        assertThat(RateLimitGroup.of("POST", "/api/event/create")).isEmpty();
        assertThat(RateLimitGroup.of(null, null)).isEmpty();
    }
}
