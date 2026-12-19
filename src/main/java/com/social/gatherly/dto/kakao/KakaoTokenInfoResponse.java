package com.social.gatherly.dto.kakao;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 카카오 액세스 토큰 정보 (GET /v1/user/access_token_info)
 * 토큰을 발급한 앱(app_id)이 이 서버가 쓰는 카카오 앱인지 확인할 때 사용한다
 */
@Getter
@Setter
@NoArgsConstructor
public class KakaoTokenInfoResponse {
    //카카오 유저 ID (앱마다 다릅니다)
    private Long id;

    //토큰을 발급한 카카오 앱 ID
    @JsonProperty("app_id")
    private Long appId;

    //남은 유효 시간 (초)
    @JsonProperty("expires_in")
    private Long expiresIn;
}
