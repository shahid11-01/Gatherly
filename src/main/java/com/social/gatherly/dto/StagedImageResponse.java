package com.social.gatherly.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

//미리 올린 이미지 한 장 (POST /api/event/staged-images). 이벤트 생성 시 imageTokens 로 보냅니다.
@Getter
@AllArgsConstructor
public class StagedImageResponse {
    private String token;
}
