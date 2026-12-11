package com.social.gatherly.dto.admin;

import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Users;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

//관리자 페이지 유저 목록 항목
@Getter
@Builder
public class AdminUserResponse {
    private Long userId;
    private String userName;
    private String email;
    private String userPhone;
    private String profileImageUrl;
    private Provider provider;
    private Role role;
    private LocalDateTime createdAt;

    public static AdminUserResponse from(Users user, String domain) {
        return AdminUserResponse.builder()
                .userId(user.getUserId())
                //CHAR 컬럼이라 뒤 공백 제거
                .userName(user.getUserName() != null ? user.getUserName().trim() : null)
                .email(user.getEmail() != null ? user.getEmail().trim() : null)
                .userPhone(user.getUserPhone())
                .profileImageUrl(PublicUrlResolver.join(domain, user.getProfileImageUrl()))
                .provider(user.getProvider())
                .role(user.getRole())
                .createdAt(user.getCreatedAt())
                .build();
    }
}
