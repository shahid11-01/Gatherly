package com.social.gatherly.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

//만료된 미리 올린 이미지 정리 (ImageService.cleanupStaging) 를 위한 스케줄링.
//이미지 처리 스레드 풀은 ImageProcessingService 안에 따로 둡니다
//(Executor 빈을 등록하면 Spring Boot 기본 applicationTaskExecutor 가 만들어지지 않기 때문)
@Configuration
@EnableScheduling
public class ImageProcessingConfig {
}
