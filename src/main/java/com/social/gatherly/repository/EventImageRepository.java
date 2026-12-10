package com.social.gatherly.repository;


import com.social.gatherly.entity.EventImageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EventImageRepository extends JpaRepository<EventImageEntity, Long> {
    @Query("SELECT e.eventImageUrl  FROM EventImageEntity  e WHERE e.event.eventId = :eventId")
    List<String> findEventImageUrlsByEventId(@Param("eventId") Long eventId);

    //유저 삭제 시 호스트한 모든 이벤트의 이미지 경로 (커밋 후 파일 삭제용)
    @Query("SELECT i.eventImageUrl FROM EventImageEntity i WHERE i.event.host.userId = :userId")
    List<String> findEventImageUrlsByHostId(@Param("userId") Long userId);

    long countByEventEventId(Long eventId);

    @Query("SELECT COUNT(i) FROM EventImageEntity i WHERE i.event.host.userId = :userId")
    long countByHostId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM EventImageEntity i WHERE i.event IN (SELECT e FROM Event e WHERE e.host.userId = :userId)")
    int deleteAllByHostId(@Param("userId") Long userId);
}
