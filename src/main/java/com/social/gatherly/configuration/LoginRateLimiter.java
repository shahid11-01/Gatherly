package com.social.gatherly.configuration;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;

import java.time.Duration;
import java.util.Arrays;

//(그룹, 클라이언트 IP) 마다 메모리 토큰 버킷 하나 (Bucket4j).
//- 서버 인스턴스 하나 기준입니다. 여러 대로 늘리면 Redis 기반(bucket4j-redis)으로 바꿔야 합니다.
//- 버킷은 period 동안 안 쓰이면 지웁니다: 그때쯤엔 어차피 가득 찬 상태라 새로 만든 것과 같습니다.
public class LoginRateLimiter {

    //요청 허용 여부. 거부면 retryAfterSeconds 뒤에 다시 시도할 수 있습니다 (최소 1초)
    public record Decision(boolean allowed, long retryAfterSeconds) {
        static final Decision ALLOW = new Decision(true, 0);
    }

    private final RateLimitProperties properties;
    private final TimeMeter timeMeter;
    private final Cache<String, Bucket> buckets;

    public LoginRateLimiter(RateLimitProperties properties) {
        this(properties, TimeMeter.SYSTEM_MILLISECONDS);
    }

    //테스트에서 시간을 직접 움직이기 위한 생성자
    LoginRateLimiter(RateLimitProperties properties, TimeMeter timeMeter) {
        this.properties = properties;
        this.timeMeter = timeMeter;
        Duration longestPeriod = Arrays.stream(RateLimitGroup.values())
                .map(g -> properties.limitOf(g).getPeriod())
                .max(Duration::compareTo)
                .orElse(Duration.ofMinutes(1));
        this.buckets = Caffeine.newBuilder()
                .maximumSize(properties.getMaxTrackedClients())
                .expireAfterAccess(longestPeriod)
                .build();
        validate();
    }

    //잘못된 설정(0 이하)은 시작할 때 바로 알려 줍니다
    private void validate() {
        for (RateLimitGroup group : RateLimitGroup.values()) {
            RateLimitProperties.Limit limit = properties.limitOf(group);
            if (limit.getCapacity() <= 0 || limit.getPeriod() == null || limit.getPeriod().isNegative() || limit.getPeriod().isZero()) {
                throw new IllegalStateException("rate-limit." + group.name().toLowerCase()
                        + " needs capacity > 0 and a positive period");
            }
        }
    }

    public Decision tryConsume(RateLimitGroup group, String clientIp) {
        if (!properties.isEnabled()) {
            return Decision.ALLOW;
        }
        String key = group.name() + "|" + (clientIp == null ? "unknown" : clientIp);
        Bucket bucket = buckets.get(key, k -> newBucket(properties.limitOf(group)));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return Decision.ALLOW;
        }
        long seconds = (probe.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L;
        return new Decision(false, Math.max(1, seconds));
    }

    private Bucket newBucket(RateLimitProperties.Limit limit) {
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(limit.getCapacity())
                .refillGreedy(limit.getCapacity(), limit.getPeriod())
                .build();
        return Bucket.builder()
                .addLimit(bandwidth)
                .withCustomTimePrecision(timeMeter)
                .build();
    }
}
