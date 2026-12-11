package com.social.gatherly.dto;


import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.entity.EventImageEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class EventImageResponse {
    private Long id;

    //업로드한 원본 (기존 필드, 그대로 유지)
    private String url;

    //상세 화면용 정규화 이미지 (긴 변 ≤ 1600px). 아직 처리 전이거나 이전 이미지는 원본 URL.
    private String displayUrl;

    //목록 화면용 썸네일 (긴 변 ≤ 400px). 없으면 displayUrl 과 같음.
    private String thumbnailUrl;

    public static EventImageResponse of(EventImageEntity image, String domain) {
        return EventImageResponse.builder()
                .id(image.getEventImageId())
                .url(PublicUrlResolver.join(domain, image.originalPath()))
                .displayUrl(PublicUrlResolver.join(domain, image.displayPath()))
                .thumbnailUrl(PublicUrlResolver.join(domain, image.thumbnailPath()))
                .build();
    }
}
