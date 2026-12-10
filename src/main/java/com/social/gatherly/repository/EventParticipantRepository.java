package com.social.gatherly.repository;

import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventParticipant;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.entity.Users;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EventParticipantRepository extends JpaRepository<EventParticipant, Long> {
    //joinRequest -중복 요청 체크
    boolean existsByUserUserIdAndEventEventId(Long userId, Long eventId);

    boolean existsByUserAndEvent(Users user, Event event);

    //approveRequest 최대 참가자 수 체크
    Optional<EventParticipant> findByUserUserIdAndEventEventId(Long userId, Long eventId);
    Optional<EventParticipant> findByUserEmailAndEventEventId(String email, Long eventId);

    Optional<EventParticipant> findByParticipantIdAndEventEventId(Long participantId,Long eventId);

    //approveRequest -승인할 participant 조회
    int countByEventEventIdAndStatus(Long eventId, ParticipantStatus participantStatus);

    long countByUserEmail(String email);
    Optional<EventParticipant> findByEventAndUserEmail(Event event, String email);

    //참가자 목록: 유저를 함께 읽습니다 (행마다 유저를 따로 읽는 N+1 방지)
    @EntityGraph(attributePaths = {"user"})
    List<EventParticipant> findByEventOrderByRequestedAtAscParticipantIdAsc(Event event);

    @EntityGraph(attributePaths = {"user"})
    Page<EventParticipant> findByEventEventId(Long eventId, Pageable pageable);

    //여러 이벤트의 상태별 참가 수 [eventId, status, count] (목록 N+1 방지)
    @Query("SELECT p.event.eventId, p.status, COUNT(p) FROM EventParticipant p " +
            "WHERE p.event.eventId IN :eventIds GROUP BY p.event.eventId, p.status")
    List<Object[]> countByEventIdsGroupByStatus(@Param("eventIds") Collection<Long> eventIds);

    //관리자 대시보드 - 상태별 참가 요청 수
    long countByStatus(ParticipantStatus status);

    //---- 삭제 미리보기 ----
    long countByEventEventId(Long eventId);

    //유저 삭제 시 함께 지워지는 참가 기록: 본인의 참가 + 본인이 호스트한 이벤트의 참가자
    @Query("SELECT COUNT(p) FROM EventParticipant p WHERE p.user.userId = :userId OR p.event.host.userId = :userId")
    long countForUserDeletion(@Param("userId") Long userId);

    //유저 본인의 참가 기록 수
    long countByUserUserId(Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM EventParticipant p WHERE p.user.userId = :userId " +
            "OR p.event IN (SELECT e FROM Event e WHERE e.host.userId = :userId)")
    int deleteAllForUser(@Param("userId") Long userId);
}
