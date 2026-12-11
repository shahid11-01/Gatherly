package com.social.gatherly.dto;


import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.entity.Event;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Setter
@Getter
@Builder
public class EventResponseDto {
    private Long eventId;
    private String title;
    private String description;
    private LocalDateTime startDate;
    private LocalDateTime endDate;
    private EventCategory category;
    private int maxParticipants;
    //원본 이미지 URL (기존 필드, 그대로 유지)
    private List<String> imageUrls;
    //이미지별 원본/상세용/썸네일 URL (목록은 thumbnailUrl, 상세는 displayUrl 사용)
    private List<EventImageResponse> images;
    private long participantCount;
    private String hostName;
    private String myStatus;

   //participantCount: 승인된 참가자 수 (호출하는 쪽에서 집계 쿼리로 구해 넘깁니다.
   //이전에는 이벤트마다 참가자 전체를 읽어서 셌습니다 -> 목록에서 N+1)
   public static EventResponseDto from(Event event, String domain, long participantCount) {

       List<String> imageUrls = event.getImageList().stream()
               .map(img -> PublicUrlResolver.join(domain, img.getEventImageUrl()))
               .toList();
       List<EventImageResponse> images = event.getImageList().stream()
               .map(img -> EventImageResponse.of(img, domain))
               .toList();

       return EventResponseDto.builder()
               .eventId(event.getEventId())
               .title(event.getTitle())
               .description(event.getDescription())
               .startDate(event.getStartDate())
               .endDate(event.getEndDate())
               .category(event.getCategory())
               .imageUrls(imageUrls)
               .images(images)
               .hostName(event.getHost().getUserName())
               .participantCount(participantCount)
               .maxParticipants(event.getMaxParticipants())
               .build();

   }
}