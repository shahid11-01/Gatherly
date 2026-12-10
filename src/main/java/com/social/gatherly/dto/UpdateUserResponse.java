package com.social.gatherly.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

//PUT /api/auth/update 응답
//- user: 수정된 최신 사용자 정보 (앱은 이 값으로 화면 상태를 바로 갱신합니다)
//- accessToken / refreshToken: 이메일이 바뀐 경우에만 채워집니다.
//  JWT subject 가 이메일이라, 이메일 변경 후 이전 토큰으로는 사용자를 찾을 수 없기 때문입니다.
@Getter
@AllArgsConstructor
public class UpdateUserResponse {
    private UserResponseDto user;
    private String accessToken;
    private String refreshToken;
}
