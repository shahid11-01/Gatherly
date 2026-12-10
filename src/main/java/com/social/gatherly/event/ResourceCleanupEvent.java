package com.social.gatherly.event;

import java.util.List;

//DB 삭제가 커밋된 뒤에 정리할 외부 자원 (디스크 이미지 파일, Redis refresh token)
//트랜잭션이 롤백되면 이 이벤트는 처리되지 않으므로 파일이 먼저 사라지는 일이 없습니다.
public record ResourceCleanupEvent(
        List<String> imageUrls,
        List<Long> eventIds,
        List<Long> userIds,
        List<String> refreshTokenEmails
) {
    public ResourceCleanupEvent {
        imageUrls = imageUrls == null ? List.of() : List.copyOf(imageUrls);
        eventIds = eventIds == null ? List.of() : List.copyOf(eventIds);
        userIds = userIds == null ? List.of() : List.copyOf(userIds);
        refreshTokenEmails = refreshTokenEmails == null ? List.of() : List.copyOf(refreshTokenEmails);
    }

    public static ResourceCleanupEvent refreshTokensOnly(String email) {
        return new ResourceCleanupEvent(List.of(), List.of(), List.of(), List.of(email));
    }
}
