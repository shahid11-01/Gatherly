package com.social.gatherly.entity;


import com.social.gatherly.Enum.EventCategory;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
//목록 정렬(최신순), 카테고리 필터, 시작일 필터(upcoming/nearby/관리자 상태)에 쓰는 인덱스.
//ddl-auto=update 가 없는 인덱스만 추가합니다 (기존 데이터는 그대로).
//@BatchSize: 목록에서 이벤트 N개의 호스트/이미지/참가자를 N번이 아니라 IN 쿼리 한 번으로 읽습니다 (N+1 방지)
@Table(name = "event", indexes = {
        @Index(name = "idx_event_created_at", columnList = "created_at, event_id"),
        @Index(name = "idx_event_category_created_at", columnList = "category, created_at"),
        @Index(name = "idx_event_start_date", columnList = "start_date")
})
@BatchSize(size = 50)
public class Event {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long eventId;

    @Column(name = "title", columnDefinition = "CHAR(100)", nullable = false, length = 100)
    private String title;

    @Column(name= "description",columnDefinition = "TEXT", nullable = false)
    private String description;

    @Column(name="start_date", nullable = false)
    private LocalDateTime startDate;

    @Column(name="end_date", nullable = false)
    private LocalDateTime endDate;

    @Column(name="max_participants", nullable = false)
    private int maxParticipants = 1;

    @Enumerated(EnumType.STRING)
    @Column( nullable = false)
    private EventCategory category;

    @Column(name= "created_at", columnDefinition = "DATETIME", updatable = false)
    @CreationTimestamp
    private LocalDateTime createdAt;

    //이벤트 이미지 리스트
    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    private List<EventImageEntity>imageList = new ArrayList<>();


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_id", nullable = false)
    private Users host;

    @OneToMany(mappedBy = "event", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    private List<EventParticipant> participants = new ArrayList<>();


}
