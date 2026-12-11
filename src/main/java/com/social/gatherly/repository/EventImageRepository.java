package com.social.gatherly.repository;


import com.social.gatherly.entity.EventImageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EventImageRepository extends JpaRepository<EventImageEntity, Long> {
    @Query("SELECT e.eventImageUrl  FROM EventImageEntity  e WHERE e.event.eventId = :eventId")
    List<String> findEventImageUrlsByEventId(@Param("eventId") Long eventId);

    //유저 삭제 시 호스트한 모든 이벤트의 이미지 경로 (커밋 후 파일 삭제용)
    @Query("SELECT i.eventImageUrl FROM EventImageEntity i WHERE i.event.host.userId = :userId")
    List<String> findEventImageUrlsByHostId(@Param("userId") Long userId);

    //원본/정규화/썸네일 경로 [url, normalizedUrl, thumbnailUrl] (커밋 후 모든 버전의 파일 삭제용)
    @Query("SELECT i.eventImageUrl, i.normalizedUrl, i.thumbnailUrl FROM EventImageEntity i WHERE i.event.eventId = :eventId")
    List<Object[]> findVersionUrlsByEventId(@Param("eventId") Long eventId);

    @Query("SELECT i.eventImageUrl, i.normalizedUrl, i.thumbnailUrl FROM EventImageEntity i WHERE i.event.host.userId = :userId")
    List<Object[]> findVersionUrlsByHostId(@Param("userId") Long userId);

    //[url, normalizedUrl, thumbnailUrl] 행 목록 → null 이 아닌 경로만 한 목록으로
    static List<String> flattenVersionUrls(Collection<Object[]> rows) {
        List<String> urls = new ArrayList<>();
        for (Object[] row : rows) {
            for (Object url : row) {
                if (url instanceof String s && !s.isBlank()) {
                    urls.add(s.trim());
                }
            }
        }
        return urls;
    }

    @Query("SELECT i.eventImageUrl FROM EventImageEntity i WHERE i.eventImageId = :id")
    Optional<String> findOriginalUrlById(@Param("id") Long id);

    //이벤트 생성/업로드 응답용 (넣은 순서)
    List<EventImageEntity> findByEventEventIdOrderByEventImageIdAsc(Long eventId);

    //처리 결과 저장. 행이 그 사이 삭제되었으면 0 (호출한 쪽이 만든 파일을 지움)
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE EventImageEntity i SET i.normalizedUrl = :normalizedUrl, i.thumbnailUrl = :thumbnailUrl WHERE i.eventImageId = :id")
    int updateVariants(@Param("id") Long id, @Param("normalizedUrl") String normalizedUrl,
                       @Param("thumbnailUrl") String thumbnailUrl);

    long countByEventEventId(Long eventId);

    @Query("SELECT COUNT(i) FROM EventImageEntity i WHERE i.event.host.userId = :userId")
    long countByHostId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM EventImageEntity i WHERE i.event IN (SELECT e FROM Event e WHERE e.host.userId = :userId)")
    int deleteAllByHostId(@Param("userId") Long userId);
}
