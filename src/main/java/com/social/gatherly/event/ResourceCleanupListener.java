package com.social.gatherly.event;

import com.social.gatherly.service.AuthUserCache;
import com.social.gatherly.service.ImageService;
import com.social.gatherly.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

//삭제 트랜잭션이 성공적으로 커밋된 뒤에만 파일과 refresh token 을 지웁니다.
//여기서 생긴 오류는 기록만 하고 삭제 요청은 성공으로 끝납니다 (DB 는 이미 커밋됨).
@Slf4j
@Component
@RequiredArgsConstructor
public class ResourceCleanupListener {

    private final ImageService imageService;
    private final RefreshTokenService refreshTokenService;
    private final AuthUserCache authUserCache;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommitted(ResourceCleanupEvent event) {
        for (String url : event.imageUrls()) {
            safely(() -> imageService.deleteStoredImage(url), "image " + url);
        }
        for (Long eventId : event.eventIds()) {
            safely(() -> imageService.deleteEventImageDirectory(eventId), "event dir " + eventId);
        }
        for (Long userId : event.userIds()) {
            safely(() -> imageService.deleteUserImageDirectory(userId), "user dir " + userId);
        }
        for (String email : event.refreshTokenEmails()) {
            //삭제되었거나 이메일이 바뀐 유저: JWT 필터 캐시도 바로 비웁니다
            authUserCache.evict(email);
            safely(() -> refreshTokenService.deleteRefreshToken(email), "refresh token");
        }
    }

    private void safely(Runnable task, String what) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.warn("커밋 후 정리 작업 실패 ({}): {}", what, e.getMessage());
        }
    }
}
