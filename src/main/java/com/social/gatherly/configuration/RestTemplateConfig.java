package com.social.gatherly.configuration;


import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;


/**
 * 외부 API(Kakao)와
 * 통신하기 위해 사용합니다
 */
@Configuration
public class RestTemplateConfig {

    //타임아웃이 없으면 카카오 API 가 응답하지 않을 때 요청 스레드(Tomcat)가 무한히 묶입니다
    @Bean
    public RestTemplate restTemplate() {
        //HTTP 요청을 보내는 객체입니다
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(3).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(5).toMillis());
        return new RestTemplate(factory);
    }
}
