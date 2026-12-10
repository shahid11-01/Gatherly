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
@Table(name =  "event_participant",
uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_event",
        columnNames = {"user_id", "event_id"})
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
