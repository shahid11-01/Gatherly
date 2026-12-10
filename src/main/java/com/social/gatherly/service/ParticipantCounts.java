package com.social.gatherly.service;

import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.entity.Event;
import com.social.gatherly.repository.EventParticipantRepository;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

//이벤트별 참가 상태 수 (APPROVED / PENDING / REJECTED)
//목록에서 이벤트마다 참가자 전체를 읽는 대신 GROUP BY 쿼리 한 번으로 셉니다 (N+1 방지).
public final class ParticipantCounts {

    private static final ParticipantCounts EMPTY = new ParticipantCounts(Map.of());

    private final Map<Long, Map<ParticipantStatus, Long>> counts;

    private ParticipantCounts(Map<Long, Map<ParticipantStatus, Long>> counts) {
        this.counts = counts;
    }

    public static ParticipantCounts forEvents(EventParticipantRepository repository, Collection<Event> events) {
        List<Long> ids = events.stream().map(Event::getEventId).toList();
        if (ids.isEmpty()) {
            return EMPTY;
        }
        Map<Long, Map<ParticipantStatus, Long>> counts = new HashMap<>();
        for (Object[] row : repository.countByEventIdsGroupByStatus(ids)) {
            Long eventId = (Long) row[0];
            ParticipantStatus status = (ParticipantStatus) row[1];
            long count = ((Number) row[2]).longValue();
            counts.computeIfAbsent(eventId, id -> new EnumMap<>(ParticipantStatus.class)).put(status, count);
        }
        return new ParticipantCounts(counts);
    }

    public long of(Long eventId, ParticipantStatus status) {
        Map<ParticipantStatus, Long> perStatus = counts.get(eventId);
        return perStatus == null ? 0 : perStatus.getOrDefault(status, 0L);
    }
}
