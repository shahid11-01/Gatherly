package com.social.gatherly.configuration;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

//로그인/비밀번호/회원가입 API 의 IP 별 요청 제한 설정 (rate-limit.*).
//각 그룹은 "period 동안 capacity 번" 입니다. 다 쓰면 429 TOO_MANY_REQUESTS + Retry-After 로 응답합니다.
//토큰 버킷이라 한 번에 capacity 번까지 보낼 수 있고, 그 뒤로는 period/capacity 마다 한 번씩 다시 허용됩니다.
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "rate-limit")
public class RateLimitProperties {

    //false 면 제한하지 않습니다 (테스트용)
    private boolean enabled = true;

    //메모리에 기억하는 (그룹, IP) 버킷 수의 상한. 넘치면 오래 안 쓴 것부터 지웁니다 (요청이 많아도 메모리가 한정됨)
    private long maxTrackedClients = 100_000;

    //로컬 로그인, 카카오 로그인, 구글 로그인
    private Limit login = new Limit(10, Duration.ofMinutes(1));

    //비밀번호 변경, 비밀번호 확인
    private Limit password = new Limit(5, Duration.ofMinutes(1));

    //회원가입
    private Limit signup = new Limit(5, Duration.ofMinutes(1));

    @Getter
    @Setter
    public static class Limit {
        private int capacity;
        private Duration period;

        public Limit() {
        }

        public Limit(int capacity, Duration period) {
            this.capacity = capacity;
            this.period = period;
        }
    }

    public Limit limitOf(RateLimitGroup group) {
        return switch (group) {
            case LOGIN -> login;
            case PASSWORD -> password;
            case SIGNUP -> signup;
        };
    }
}
