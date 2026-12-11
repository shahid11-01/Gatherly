package com.social.gatherly.dto;

import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Users;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import org.apache.catalina.User;

@Getter
@Setter
@Builder
@AllArgsConstructor
public class UserResponseDto {
    private Long userId;

    private String userName;

    private String email;

    private String userPhone;

    private  String profileImageUrl;

    private Provider provider;

    //클라이언트에서 관리자 메뉴 표시 여부 판단용
    private Role role;

    public static UserResponseDto from (Users user, String domain) {
        return  UserResponseDto.builder()
                .userId(user.getUserId())
                .userName(user.getUserName())
                .email(user.getEmail())
                .userPhone(user.getUserPhone())
                .profileImageUrl(PublicUrlResolver.join(domain, user.getProfileImageUrl()))
                .provider(user.getProvider())
                .role(user.getRole())
                .build();
    }
}
