package com.social.gatherly.service;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

//JWT 필터가 요청마다 유저(권한)를 DB 에서 다시 읽지 않도록 하는 짧은 메모리 캐시입니다.
//
//보안 기준
//- 서명/만료 검사는 캐시와 관계없이 요청마다 합니다.
//- 항목은 TTL(30초) 뒤에 사라지므로, 어떤 경우에도 권한 변경/삭제가 30초 안에 반영됩니다.
//- 권한 변경, 이메일 변경, 유저 삭제는 커밋 직후 해당 이메일을 바로 지웁니다 (evictAfterCommit).
//- 로그인(비밀번호 확인)은 이 캐시를 쓰지 않습니다 (CustomUserDetailsService.loadUserByUsername).
//서버가 여러 대가 되면 각 서버의 캐시가 따로이므로, 다른 서버에서는 최대 TTL 만큼 늦게 반영됩니다.
@Component
public class AuthUserCache {

    static final Duration TTL = Duration.ofSeconds(30);
    private static final int MAX_ENTRIES = 10_000;

    private record Entry(UserDetails user, long expiresAtNanos) {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    public UserDetails get(String email) {
        Entry entry = entries.get(key(email));
        if (entry == null) {
            return null;
        }
        if (System.nanoTime() - entry.expiresAtNanos() > 0) {
            entries.remove(key(email), entry);
            return null;
        }
        return entry.user();
    }

    public void put(String email, UserDetails user) {
        if (entries.size() >= MAX_ENTRIES) {
            //간단한 상한: 넘치면 비웁니다 (다음 요청들이 다시 채움)
            entries.clear();
        }
        entries.put(key(email), new Entry(user, System.nanoTime() + TTL.toNanos()));
    }

    public void evict(String email) {
        if (email != null) {
            entries.remove(key(email));
        }
    }

    //트랜잭션 안이면 커밋 후에, 아니면 바로 지웁니다.
    //(커밋 전에 지우면 그 사이 요청이 아직 바뀌기 전 값을 다시 캐시할 수 있기 때문)
    public void evictAfterCommit(String email) {
        if (email == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict(email);
                }
            });
        } else {
            evict(email);
        }
    }

    public void clear() {
        entries.clear();
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
