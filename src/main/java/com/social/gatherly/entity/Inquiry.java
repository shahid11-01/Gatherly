package com.social.gatherly.entity;

import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

//유저 문의 (질문 / 불만)
//- user : 문의한 유저. 유저가 삭제되면 문의도 함께 삭제됩니다.
//- event: 관련 이벤트 (선택). 이벤트가 삭제되면 null 이 되고, eventTitle 에 남긴 제목으로 문의는 계속 남습니다.
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "inquiry", indexes = {
        @Index(name = "idx_inquiry_status", columnList = "status"),
        @Index(name = "idx_inquiry_created_at", columnList = "created_at")
})
public class Inquiry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inquiry_id")
    private Long inquiryId;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Users user;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Event event;

    //문의 작성 시점의 이벤트 제목 (이벤트가 삭제되어도 남습니다)
    @Column(name = "event_title", length = 100)
    private String eventTitle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InquiryCategory category;

    @Column(nullable = false, length = 100)
    private String subject;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InquiryStatus status;

    @Column(name = "admin_reply", columnDefinition = "TEXT")
    private String adminReply;

    @Column(name = "replied_at", columnDefinition = "DATETIME")
    private LocalDateTime repliedAt;

    @CreationTimestamp
    @Column(name = "created_at", columnDefinition = "DATETIME", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", columnDefinition = "DATETIME")
    private LocalDateTime updatedAt;
}
