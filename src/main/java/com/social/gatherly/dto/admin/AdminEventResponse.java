package com.social.gatherly.dto.admin;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.EventStatusFilter;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.dto.EventImageResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

//관리자 이벤트 목록/상세 항목
@Getter
@Builder
public class AdminEventResponse {
    private Long eventId;
    private String title;
    private String description;
    private EventCategory category;
    private LocalDateTime startDate;
    private LocalDateTime endDate;
    private LocalDateTime createdAt;
    private int maxParticipants;
    private EventStatusFilter status;    //UPCOMING / ONGOING / ENDED

    private Long hostId;
    private String hostName;
    private String hostEmail;

    private String thumbnailUrl;
    private List<EventImageResponse> images;

    private long approvedCount;
    private long pendingCount;
    private long rejectedCount;

    public static EventStatusFilter statusOf(Event event, LocalDateTime now) {
        if (event.getStartDate() != null && event.getStartDate().isAfter(now)) {
            return EventStatusFilter.UPCOMING;
        }
        if (event.getEndDate() != null && event.getEndDate().isBefore(now)) {
            return EventStatusFilter.ENDED;
        }
        return EventStatusFilter.ONGOING;
    }

    public static AdminEventResponse from(Event event, String domain, LocalDateTime now) {
        List<EventImageResponse> images = event.getImageList().stream()
                .map(img -> EventImageResponse.builder()
                        .id(img.getEventImageId())
                        .url(domain + img.getEventImageUrl().trim())
                        .build())
                .toList();
        long approved = event.getParticipants().stream().filter(p -> p.getStatus() == ParticipantStatus.APPROVED).count();
        long pending = event.getParticipants().stream().filter(p -> p.getStatus() == ParticipantStatus.PENDING).count();
        long rejected = event.getParticipants().stream().filter(p -> p.getStatus() == ParticipantStatus.REJECTED).count();
        Users host = event.getHost();

        return AdminEventResponse.builder()
                .eventId(event.getEventId())
                .title(event.getTitle() != null ? event.getTitle().trim() : null)
                .description(event.getDescription())
                .category(event.getCategory())
                .startDate(event.getStartDate())
                .endDate(event.getEndDate())
                .createdAt(event.getCreatedAt())
                .maxParticipants(event.getMaxParticipants())
                .status(statusOf(event, now))
                .hostId(host != null ? host.getUserId() : null)
                .hostName(host != null && host.getUserName() != null ? host.getUserName().trim() : null)
                .hostEmail(host != null && host.getEmail() != null ? host.getEmail().trim() : null)
                .thumbnailUrl(images.isEmpty() ? null : images.get(0).getUrl())
                .images(images)
                .approvedCount(approved)
                .pendingCount(pending)
                .rejectedCount(rejected)
                .build();
    }
}
