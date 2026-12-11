package com.social.gatherly.dto.inquiry;

import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

//문의 응답 (유저 / 관리자 공통)
@Getter
@Builder
public class InquiryResponse {
    private Long inquiryId;
    private InquiryCategory category;
    private String subject;
    private String message;
    private InquiryStatus status;
    private String adminReply;
    private LocalDateTime repliedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    //관련 이벤트: 삭제되면 eventId 는 null, eventTitle 은 남고 eventDeleted = true
    private Long eventId;
    private String eventTitle;
    private boolean eventDeleted;

    private Long userId;
    private String userName;
    private String userEmail;
    private String userProfileImageUrl;

    public static InquiryResponse from(Inquiry inquiry, String domain) {
        Event event = inquiry.getEvent();
        Users user = inquiry.getUser();
        String eventTitle = event != null && event.getTitle() != null ? event.getTitle().trim() : inquiry.getEventTitle();
        return InquiryResponse.builder()
                .inquiryId(inquiry.getInquiryId())
                .category(inquiry.getCategory())
                .subject(inquiry.getSubject())
                .message(inquiry.getMessage())
                .status(inquiry.getStatus())
                .adminReply(inquiry.getAdminReply())
                .repliedAt(inquiry.getRepliedAt())
                .createdAt(inquiry.getCreatedAt())
                .updatedAt(inquiry.getUpdatedAt())
                .eventId(event != null ? event.getEventId() : null)
                .eventTitle(eventTitle)
                .eventDeleted(event == null && inquiry.getEventTitle() != null)
                .userId(user != null ? user.getUserId() : null)
                .userName(user != null && user.getUserName() != null ? user.getUserName().trim() : null)
                .userEmail(user != null && user.getEmail() != null ? user.getEmail().trim() : null)
                .userProfileImageUrl(user != null ? PublicUrlResolver.join(domain, user.getProfileImageUrl()) : null)
                .build();
    }
}
