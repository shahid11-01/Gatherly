package com.social.gatherly.repository;

import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.entity.Inquiry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InquiryRepository extends JpaRepository<Inquiry, Long>, JpaSpecificationExecutor<Inquiry> {

    //내 문의 목록 (최신순)
    @EntityGraph(attributePaths = {"user", "event"})
    Page<Inquiry> findByUserEmail(String email, Pageable pageable);

    //내 문의 상세 (다른 유저의 문의는 찾지 못하게 이메일까지 확인)
    @EntityGraph(attributePaths = {"user", "event"})
    Optional<Inquiry> findByInquiryIdAndUserEmail(Long inquiryId, String email);

    @EntityGraph(attributePaths = {"user", "event"})
    Optional<Inquiry> findWithUserByInquiryId(Long inquiryId);

    //관리자 대시보드
    long countByStatus(InquiryStatus status);

    @EntityGraph(attributePaths = {"user", "event"})
    List<Inquiry> findTop5ByOrderByCreatedAtDesc();

    //---- 삭제 미리보기 ----
    long countByEventEventId(Long eventId);

    long countByUserUserId(Long userId);

    //다른 유저가 이 유저의 이벤트에 대해 남긴 문의 (유저 삭제 시 이벤트 연결만 끊고 남깁니다)
    @Query("SELECT COUNT(i) FROM Inquiry i WHERE i.event.host.userId = :userId AND i.user.userId <> :userId")
    long countOthersOnHostedEvents(@Param("userId") Long userId);

    //---- 삭제 (FK 순서대로 호출) ----
    //이벤트 삭제 전: 문의는 남기고 이벤트 연결만 끊습니다 (eventTitle 은 그대로)
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Inquiry i SET i.event = null WHERE i.event.eventId = :eventId")
    int detachEvent(@Param("eventId") Long eventId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Inquiry i SET i.event = null WHERE i.event IN (SELECT e FROM Event e WHERE e.host.userId = :userId)")
    int detachEventsHostedBy(@Param("userId") Long userId);

    //상태가 그대로일 때만 삭제 (확인과 삭제를 한 문장으로)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Inquiry i WHERE i.inquiryId = :inquiryId AND i.user.userId = :userId AND i.status = :status")
    int deleteIfStatus(@Param("inquiryId") Long inquiryId, @Param("userId") Long userId,
                       @Param("status") InquiryStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Inquiry i WHERE i.user.userId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
