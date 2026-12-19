package com.social.gatherly.configuration;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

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
    //CORS 허용 Origin 목록 (쉼표로 구분). 환경 변수 CORS_ALLOWED_ORIGINS
    private List<String> corsAllowedOrigins = new ArrayList<>(List.of("http://localhost:8081"));

}
