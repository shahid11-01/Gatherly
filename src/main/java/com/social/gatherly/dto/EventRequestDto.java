package com.social.gatherly.dto;


import com.social.gatherly.Enum.EventCategory;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
public class EventRequestDto {
    private String title;

    private String description;

    private LocalDateTime startDate;

    private LocalDateTime endDate;

    private int maxParticipants;

    private EventCategory category;

    //선택: 미리 올린 이미지 token (POST /api/event/staged-images 응답). 이벤트와 같은 트랜잭션에서 연결됩니다.
    //없으면 이전처럼 이벤트만 만들고, 이미지는 POST /api/event/{eventId}/images 로 따로 올릴 수 있습니다.
    private List<String> imageTokens;

}
