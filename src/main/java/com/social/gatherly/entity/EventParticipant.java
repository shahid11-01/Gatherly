package com.social.gatherly.entity;

import com.social.gatherly.Enum.ParticipantStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
//uk_user_event: 같은 유저가 같은 이벤트에 신청을 두 번 만들 수 없습니다 (동시 요청도 DB 가 막습니다)
//idx_participant_event_status: 이벤트별 승인/대기 수 집계, idx_participant_status: 대시보드 상태별 수
@Table(name =  "event_participant",
uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_event",
        columnNames = {"user_id", "event_id"})
},
indexes = {
        @Index(name = "idx_participant_event_status", columnList = "event_id, status"),
        @Index(name = "idx_participant_status", columnList = "status")
})
public class EventParticipant {
    @Id
    @GeneratedValue(strategy =  GenerationType.IDENTITY)
    private Long participantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ParticipantStatus status;

    @Column(name="requested_at", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime requestedAt;

    @Column(name = "approved_at", nullable = true, columnDefinition = "DATETIME")
    private LocalDateTime approvedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private Users user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;




}
