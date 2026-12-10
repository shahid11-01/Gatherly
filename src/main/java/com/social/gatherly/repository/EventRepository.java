package com.social.gatherly.repository;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.entity.Event;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.entity.Users;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long >, JpaSpecificationExecutor<Event> {
    //upcoming 이벤트
    Page<Event> findByStartDateAfterOrderByStartDateAsc(LocalDateTime now, Pageable pageable);
    Page<Event> findByCategory(EventCategory category, Pageable pageable);

    //참가 승인 시 이벤트 행을 잠가(SELECT ... FOR UPDATE) 동시 승인으로 정원을 넘지 않게 합니다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Event e WHERE e.eventId = :eventId")
    Optional<Event> findByIdForUpdate(@Param("eventId") Long eventId);
    //인기 있는 이벤트
    @Query(
            value = "SELECT e FROM Event e LEFT JOIN e.participants p GROUP BY e ORDER BY COUNT(p) DESC",
            countQuery = "SELECT COUNT(e) FROM Event e"
    )
    Page<Event> findAllOrderByParticipantCountDesc(Pageable pageable);

    //이미지 업로드 전 호스트 확인 (이벤트/호스트 엔티티 전체를 읽지 않고, 트랜잭션 없이 쓸 수 있도록 값만 조회)
    @Query("SELECT e.host.email FROM Event e WHERE e.eventId = :eventId")
    Optional<String> findHostEmailByEventId(@Param("eventId") Long eventId);

    //hosted 이벤트
    Page<Event> findByHostOrderByStartDateDesc(Users host, Pageable pageable);
    long countByHost(Users host);





    //참여한 이벤트
    @Query(
            value = "SELECT p.event FROM EventParticipant p WHERE p.user.email = :email AND p.status = :status",
            countQuery = "SELECT COUNT(p) FROM EventParticipant p WHERE p.user.email = :email AND p.status = :status"
    )
    Page<Event> findJoinedByEmail(@Param("email") String email,
                                  @Param("status") ParticipantStatus status,
                                  Pageable pageable);

   Page<Event> findByTitleContainingIgnoreCase(String title, Pageable pageable);

    //관리자 대시보드 - 시작 전 이벤트 수
    long countByStartDateAfter(LocalDateTime now);

    //관리자 대시보드 - 기간별 새 이벤트 수
    long countByCreatedAtAfter(LocalDateTime dateTime);

    //관리자 대시보드 - 카테고리별 이벤트 수 [category, count]
    @Query("SELECT e.category, COUNT(e) FROM Event e GROUP BY e.category")
    List<Object[]> countGroupByCategory();

    //관리자 대시보드 - 최근 이벤트
    @EntityGraph(attributePaths = {"host"})
    List<Event> findTop5ByOrderByCreatedAtDescEventIdDesc();

    //---- 유저 삭제 ----
    @Query("SELECT e.eventId FROM Event e WHERE e.host.userId = :userId")
    List<Long> findEventIdsByHostId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Event e WHERE e.host.userId = :userId")
    int deleteAllByHostId(@Param("userId") Long userId);
}
