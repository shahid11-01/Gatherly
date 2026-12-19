package com.social.gatherly.configuration;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "kakao")
public class KakaoProperties {
    private String userInfoUri;

    //Access Token -> 토큰을 발급한 앱 ID (app_id) 확인
    private String tokenInfoUri = "https://kapi.kakao.com/v1/user/access_token_info";

    //이 환경이 쓰는 카카오 앱의 숫자 ID (환경 변수 KAKAO_APP_ID). 비어 있으면 앱 ID 확인을 건너뜁니다 (로컬 개발)
    private String appId;

    //숫자가 아닌 값은 시작할 때 바로 알려 줍니다 (로그인할 때마다 실패하는 대신)
    @PostConstruct
    void validate() {
        Long expected = expectedAppId();
        if (expected == null) {
            log.info("KAKAO_APP_ID is not set: Kakao tokens from any Kakao app are accepted");
        } else {
            log.info("Kakao login accepts tokens of Kakao app {} only", expected);
        }
    }

    //설정된 앱 ID, 없으면 null
    public Long expectedAppId() {
        if (appId == null || appId.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(appId.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("kakao.app-id (KAKAO_APP_ID) must be the numeric Kakao app ID, got: " + appId);
        }
    }
}
