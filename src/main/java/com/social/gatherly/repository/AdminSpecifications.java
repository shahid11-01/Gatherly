package com.social.gatherly.repository;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.EventStatusFilter;
import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

//관리자 목록 검색 조건 (선택 필터를 null 파라미터 없이 조합하기 위해 Specification 사용)
public final class AdminSpecifications {

    private AdminSpecifications() {
    }

    private static String likePattern(String keyword) {
        String escaped = keyword.toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    //이벤트: 제목/호스트 이름/호스트 이메일 검색 + 카테고리 + 상태(시작 전/진행 중/종료)
    public static Specification<Event> events(String keyword, EventCategory category,
                                              EventStatusFilter status, LocalDateTime now) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.isBlank()) {
                Join<Event, Users> host = root.join("host", JoinType.INNER);
                String pattern = likePattern(keyword.trim());
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(host.get("userName")), pattern, '\\'),
                        cb.like(cb.lower(host.get("email")), pattern, '\\')
                ));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (status != null) {
                switch (status) {
                    case UPCOMING -> predicates.add(cb.greaterThan(root.get("startDate"), now));
                    case ONGOING -> {
                        predicates.add(cb.lessThanOrEqualTo(root.get("startDate"), now));
                        predicates.add(cb.greaterThanOrEqualTo(root.get("endDate"), now));
                    }
                    case ENDED -> predicates.add(cb.lessThan(root.get("endDate"), now));
                    case ALL -> { }
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    //문의: 제목/내용/유저 이름/이메일 검색 + 상태 + 종류
    public static Specification<Inquiry> inquiries(String keyword, InquiryStatus status, InquiryCategory category) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.isBlank()) {
                Join<Inquiry, Users> user = root.join("user", JoinType.INNER);
                String pattern = likePattern(keyword.trim());
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("subject")), pattern, '\\'),
                        cb.like(cb.lower(root.get("message")), pattern, '\\'),
                        cb.like(cb.lower(user.get("userName")), pattern, '\\'),
                        cb.like(cb.lower(user.get("email")), pattern, '\\')
                ));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
