package com.social.gatherly.entity;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Entity
@Table(name = "event_image")
@AllArgsConstructor
@NoArgsConstructor
public class EventImageEntity {
    @Id
    @Column(name ="event_image_id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long eventImageId;

    //무한 순환 참조 방지
    @ToString.Exclude
    @JoinColumn(name = "event_id")
    @ManyToOne(fetch = FetchType.LAZY)
    private Event event;

    //업로드한 원본 파일
    @Column(name = "event_image_url", columnDefinition = "CHAR(255)", nullable = false)
    private String eventImageUrl;

    //상세 화면용: 긴 변 최대 1600px, JPEG, EXIF 방향 적용, 메타데이터 제거.
    //업로드 직후(처리 전), 처리 실패, 기능 추가 전에 올린 이미지는 null → 원본을 사용합니다.
    @Column(name = "normalized_url", length = 255)
    private String normalizedUrl;

    //목록 화면용 썸네일 (긴 변 최대 400px). null 이면 normalized → 원본 순으로 사용합니다.
    @Column(name = "thumbnail_url", length = 255)
    private String thumbnailUrl;

    public EventImageEntity(Long eventImageId, Event event, String eventImageUrl) {
        this(eventImageId, event, eventImageUrl, null, null);
    }

    //상세 화면에 보여줄 경로 (정규화본, 없으면 원본)
    public String displayPath() {
        return normalizedUrl != null ? normalizedUrl : originalPath();
    }

    //목록 화면에 보여줄 경로 (썸네일, 없으면 상세용)
    public String thumbnailPath() {
        return thumbnailUrl != null ? thumbnailUrl : displayPath();
    }

    //CHAR(255) 컬럼은 DB 에 따라 뒤에 공백이 붙어 나옵니다
    public String originalPath() {
        return eventImageUrl == null ? null : eventImageUrl.trim();
    }
}
