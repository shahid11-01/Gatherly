package com.social.gatherly.dto.admin;

import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Users;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

//관리자 유저 상세 (비밀번호, 토큰, providerId 는 절대 포함하지 않습니다)
@Getter
@Builder
public class AdminUserDetailResponse {
    private Long userId;
    private String userName;
    private String email;
    private String userPhone;
    private String profileImageUrl;
    private Provider provider;
    private Role role;
    private LocalDateTime createdAt;
    private LocalDateTime modifiedAt;

    private long hostedEvents;     //호스트한 이벤트 수
    private long participations;   //참가 기록 수 (대기/승인/거절 전체)
    private long inquiries;        //문의 수

    public static AdminUserDetailResponse from(Users user, String domain,
                                               long hostedEvents, long participations, long inquiries) {
        return AdminUserDetailResponse.builder()
                .userId(user.getUserId())
                .userName(user.getUserName() != null ? user.getUserName().trim() : null)
                .email(user.getEmail() != null ? user.getEmail().trim() : null)
                .userPhone(user.getUserPhone() != null ? user.getUserPhone().trim() : null)
                .profileImageUrl(PublicUrlResolver.join(domain, user.getProfileImageUrl()))
                .provider(user.getProvider())
                .role(user.getRole())
                .createdAt(user.getCreatedAt())
                .modifiedAt(user.getModifiedAt())
                .hostedEvents(hostedEvents)
                .participations(participations)
                .inquiries(inquiries)
                .build();
    }
}
