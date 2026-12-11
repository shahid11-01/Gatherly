package com.social.gatherly.configuration;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "global.var")
public class GlobalConfig {
    private String baseUrl;
    private String imagePath;
    private String imageDir;
    //비어 있으면 요청 호스트로 이미지 URL 을 만듭니다 (PublicUrlResolver). 환경 변수 GLOBAL_VAR_DOMAIN / APP_PUBLIC_BASE_URL
    private String domain = "";

}
