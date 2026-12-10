package com.social.gatherly.service;


import com.social.gatherly.dto.ParticipantResponse;
import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventParticipant;
import com.social.gatherly.entity.Users;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.EventNotFoundException;
import com.social.gatherly.exception.ForbiddenException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

//참가 신청 흐름: 참가 요청(PENDING) -> 호스트가 승인(APPROVED) 또는 거절(REJECTED)
//
//동시성 규칙: 한 이벤트의 참가 상태를 바꾸는 모든 작업(요청, 취소, 승인, 거절, 삭제, 탈퇴, 정원 수정)은
//먼저 이벤트 행을 비관적 쓰기 락(SELECT ... FOR UPDATE)으로 잡습니다.
//같은 이벤트에 대한 작업은 한 줄로 처리되므로
//- 승인된 참가자 수가 maxParticipants 를 넘지 않고 (동시 승인, 거절된 유저 재승인 포함)
//- 취소와 승인이 엇갈려 승인된 참가자가 "취소"로 지워지는 일이 없습니다.
//다른 이벤트끼리는 서로 기다리지 않습니다. 트랜잭션은 짧게(조회 몇 개 + 행 하나 변경) 유지합니다.
//
//주의: spring.jpa.open-in-view=false 이므로 LAZY 연관(event.getHost() 등)을 읽는 메서드는
//반드시 @Transactional 이어야 합니다 (없으면 LazyInitializationException -> 500).
@Service
@RequiredArgsConstructor
public class EventParticipantService {

    private static final int MAX_PAGE_SIZE = 100;

    private final EventRepository eventRepository;
    private final UsersRepository usersRepository;
    private final EventParticipantRepository eventParticipantRepository;

    //참가 요청
    //- 호스트 본인은 요청할 수 없음 (400 HOST_CANNOT_REQUEST)
    //- 이미 요청(대기/승인/거절)한 유저는 다시 요청할 수 없음 (400 ALREADY_REQUESTED)
    //  동시에 여러 번 보내도 uk_user_event 유니크 제약이 마지막으로 막고, 같은 에러로 응답합니다.
    //- 이미 정원이 찬 이벤트에는 요청할 수 없음 (409 JOIN_EVENT_FULL).
    //  정원은 승인 시점에 다시 확인하므로, 요청 후 정원이 차면 승인 단계에서 400 EVENT_FULL 이 됩니다.
    @Transactional
    public void joinRequest(String email, Long eventId) {
        Users user = usersRepository.findByEmail(email).
                orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));

        Event joinedEvent = lockEvent(eventId);
        if(joinedEvent.getHost().getUserId().equals(user.getUserId())) {
            throw new BadRequestException(ErrorCode.HOST_CANNOT_REQUEST);
        }

        //유저가 전에 요청하는지 안 하는지 확인
        if (eventParticipantRepository.existsByUserAndEvent(user, joinedEvent)) {
            throw new BadRequestException(ErrorCode.ALREADY_REQUESTED);
        }
        if (approvedCount(eventId) >= joinedEvent.getMaxParticipants()) {
            throw new ConflictException(ErrorCode.JOIN_EVENT_FULL);
        }

        EventParticipant joinedParticipant = new EventParticipant();
        joinedParticipant.setEvent(joinedEvent);
        joinedParticipant.setRequestedAt(LocalDateTime.now());
        joinedParticipant.setStatus(ParticipantStatus.PENDING);
        joinedParticipant.setUser(user);
        try {
            //유니크 제약 위반을 여기서 드러내서 500/DATA_CONFLICT 대신 ALREADY_REQUESTED 로 바꿉니다
            eventParticipantRepository.saveAndFlush(joinedParticipant);
        } catch (DataIntegrityViolationException e) {
            throw new BadRequestException(ErrorCode.ALREADY_REQUESTED);
        }
    }


    //대기 중(PENDING) 또는 거절된(REJECTED) 신청을 승인합니다.
    //- 호스트 본인만 가능 (403 NOT_EVENT_HOST)
    //- 이미 승인된 참가자는 409 ALREADY_APPROVED
    //- 정원이 차면 400 EVENT_FULL
    //이벤트 행을 비관적 락으로 잡은 뒤 승인 수를 세므로, 동시에 승인해도 정원을 넘지 않습니다.
    @Transactional
    public void approveRequest(String email, Long eventId, Long participantUserId) {
        Event event = lockEvent(eventId);
        requireHost(event, email);

        EventParticipant participant = findParticipant(participantUserId, eventId);
        if (participant.getStatus() == ParticipantStatus.APPROVED) {
            throw new ConflictException(ErrorCode.ALREADY_APPROVED);
        }

        //승인된 참가자 수 체크 (락을 잡은 뒤에 세야 정확합니다)
        if (approvedCount(eventId) >= event.getMaxParticipants()) {
            throw new BadRequestException(ErrorCode.EVENT_FULL);
        }

        participant.setStatus(ParticipantStatus.APPROVED);
        participant.setApprovedAt(LocalDateTime.now());
        //커밋 전에 반영해서 다음 승인 트랜잭션이 정확한 수를 보게 합니다
        eventParticipantRepository.saveAndFlush(participant);
    }

    @Transactional
    public void rejectRequest(String email, Long eventId, Long participantUserId) {
        Event event = lockEvent(eventId);
        requireHost(event, email);

        EventParticipant participant = findParticipant(participantUserId, eventId);
        if(participant.getStatus() != ParticipantStatus.PENDING) {
            throw new BadRequestException(ErrorCode.ONLY_PENDING_REJECTABLE);
        }
        participant.setStatus(ParticipantStatus.REJECTED);
    }

    //대기 중인 내 요청 취소. 이벤트 락 덕분에 호스트의 승인과 엇갈려도
    //"승인된 참가자"를 취소로 지우지 않습니다 (승인이 먼저면 400 ONLY_PENDING_CANCELLABLE).
    @Transactional
    public void cancelRequest(Long eventId,String email) {
        lockEvent(eventId);
        EventParticipant participant = eventParticipantRepository.
                findByUserEmailAndEventEventId(email,eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));

       if(participant.getStatus() != ParticipantStatus.PENDING) {
           throw new BadRequestException(ErrorCode.ONLY_PENDING_CANCELLABLE);
       }
       eventParticipantRepository.delete(participant);
    }


    //호스트가 승인된 참가자를 삭제합니다.
    @Transactional
    public void deleteParticipant(Long eventId,
                                  Long participantUserId,
                                  String email) {
        Event event = lockEvent(eventId);
        requireHost(event, email);

        EventParticipant participant = findParticipant(participantUserId, eventId);
        if (participant.getStatus() != ParticipantStatus.APPROVED) {
            throw new BadRequestException(ErrorCode.ONLY_APPROVED_REMOVABLE);
        }
        eventParticipantRepository.delete(participant);
    }

    //승인된 참가자가 스스로 나갑니다
    @Transactional
    public void leaveEvent(Long eventId, String email) {
        lockEvent(eventId);
        EventParticipant participant = eventParticipantRepository
                .findByUserEmailAndEventEventId(email, eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));
        if(participant.getStatus() != ParticipantStatus.APPROVED) {
            throw new BadRequestException(ErrorCode.NOT_APPROVED_PARTICIPANT);
        }
        eventParticipantRepository.delete(participant);
    }

    //호스트용 참가 요청 목록 (기존 형식: 배열 전체). 유저는 함께 조회합니다 (N+1 없음).
    //요청이 많을 수 있으므로 새 클라이언트는 getParticipantsPage 를 쓰세요.
    @Transactional(readOnly = true)
    public List<ParticipantResponse> getParticipants(String hostEmail, Long eventId) {
        Event event = getEvent(eventId);
        //호스트만 요청 리스트를 볼 수 있음
        requireHost(event, hostEmail);

        return eventParticipantRepository.findByEventOrderByRequestedAtAscParticipantIdAsc(event).stream()
                .map(EventParticipantService::toResponse)
                .toList();
    }

    //호스트용 참가 요청 목록 (페이지, 요청 순)
    @Transactional(readOnly = true)
    public PageResponse<ParticipantResponse> getParticipantsPage(String hostEmail, Long eventId, int page, int size) {
        if (page < 0) {
            throw new BadRequestException(ErrorCode.INVALID_PAGE);
        }
        Event event = getEvent(eventId);
        requireHost(event, hostEmail);
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageResponse.of(
                eventParticipantRepository.findByEventEventId(eventId, PageRequest.of(page, pageSize,
                        Sort.by(Sort.Order.asc("requestedAt"), Sort.Order.asc("participantId")))),
                EventParticipantService::toResponse);
    }

    private static ParticipantResponse toResponse(EventParticipant p) {
        return ParticipantResponse.builder()
                .participantId(p.getParticipantId())
                .userId(p.getUser().getUserId())
                .userName(p.getUser().getUserName())
                .status(p.getStatus())
                .requestedAt(p.getRequestedAt())
                .build();
    }

    //이벤트 행 잠금 (같은 이벤트의 참가 상태 변경을 한 줄로 세웁니다)
    private Event lockEvent(Long eventId) {
        return eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
    }

    private Event getEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
    }

    private EventParticipant findParticipant(Long participantUserId, Long eventId) {
        return eventParticipantRepository
                .findByUserUserIdAndEventEventId(participantUserId, eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));
    }

    private int approvedCount(Long eventId) {
        return eventParticipantRepository.countByEventEventIdAndStatus(eventId, ParticipantStatus.APPROVED);
    }

    private void requireHost(Event event, String email) {
        if (!event.getHost().getEmail().equals(email)) {
            throw new ForbiddenException(ErrorCode.NOT_EVENT_HOST);
        }
    }
}
