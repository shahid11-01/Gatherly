package com.social.gatherly.service;


import com.social.gatherly.dto.ParticipantResponse;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

//주의: spring.jpa.open-in-view=false 이므로 LAZY 연관(event.getHost() 등)을 읽는 메서드는
//반드시 @Transactional 이어야 합니다 (없으면 LazyInitializationException -> 500).
@Service
@RequiredArgsConstructor
public class EventParticipantService {

    private final EventRepository eventRepository;
    private final UsersRepository usersRepository;
    private final EventParticipantRepository eventParticipantRepository;

    @Transactional
    public void joinRequest(String email, Long eventId) {
        Users user = usersRepository.findByEmail(email).
                orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));

        Event joinedEvent = getEvent(eventId);
        if(joinedEvent.getHost().getEmail().equals(user.getEmail())) {
            throw new BadRequestException(ErrorCode.HOST_CANNOT_REQUEST);
        }

        //유저가 전에 요청하는지 안 하는지 확인
        boolean alreadyRequested = eventParticipantRepository.
                existsByUserAndEvent(user, joinedEvent);
        if (alreadyRequested) {
            throw new BadRequestException(ErrorCode.ALREADY_REQUESTED);
        }
        EventParticipant joinedParticipant = new EventParticipant();

        joinedParticipant.setEvent(joinedEvent);
        joinedParticipant.setRequestedAt(LocalDateTime.now());
        joinedParticipant.setStatus(ParticipantStatus.PENDING);
        joinedParticipant.setUser(user);
        eventParticipantRepository.save(joinedParticipant);

    }


    //대기 중(PENDING) 또는 거절된(REJECTED) 신청을 승인합니다.
    //- 호스트 본인만 가능 (403 NOT_EVENT_HOST)
    //- 이미 승인된 참가자는 409 ALREADY_APPROVED
    //- 정원이 차면 400 EVENT_FULL
    //이벤트 행을 비관적 락으로 잡은 뒤 승인 수를 세므로, 동시에 승인해도 정원을 넘지 않습니다.
    @Transactional
    public void approveRequest(String email, Long eventId, Long participantUserId) {

        Event event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
        //호스트 체크
        requireHost(event, email);

        //participant 조회 후 status 변경
        EventParticipant participant = eventParticipantRepository
                .findByUserUserIdAndEventEventId(participantUserId, eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));
        if (participant.getStatus() == ParticipantStatus.APPROVED) {
            throw new ConflictException(ErrorCode.ALREADY_APPROVED);
        }

        //승인된 참가자 수 체크 (락을 잡은 뒤에 세야 정확합니다)
        int approvedCount = eventParticipantRepository
                .countByEventEventIdAndStatus(eventId, ParticipantStatus.APPROVED);
        if (approvedCount >= event.getMaxParticipants()) {
            throw new BadRequestException(ErrorCode.EVENT_FULL);
        }

        participant.setStatus(ParticipantStatus.APPROVED);
        participant.setApprovedAt(LocalDateTime.now());
        //커밋 전에 반영해서 다음 승인 트랜잭션이 정확한 수를 보게 합니다
        eventParticipantRepository.saveAndFlush(participant);
    }

    @Transactional
    public void rejectRequest(String email, Long eventId, Long participantUserId) {
        Event event = getEvent(eventId);
        //호스트 체크
        requireHost(event, email);

        EventParticipant participant = eventParticipantRepository.
                findByUserUserIdAndEventEventId(participantUserId,eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));

        if(participant.getStatus() != ParticipantStatus.PENDING) {
            throw new BadRequestException(ErrorCode.ONLY_PENDING_REJECTABLE);
        }
        participant.setStatus(ParticipantStatus.REJECTED);
    }

    private Event getEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
    }

    private void requireHost(Event event, String email) {
        if (!event.getHost().getEmail().equals(email)) {
            throw new ForbiddenException(ErrorCode.NOT_EVENT_HOST);
        }
    }


    @Transactional
    public void cancelRequest(Long eventId,String email) {
        EventParticipant participant = eventParticipantRepository.
                findByUserEmailAndEventEventId(email,eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));

       if(participant.getStatus() != ParticipantStatus.PENDING) {
           throw new BadRequestException(ErrorCode.ONLY_PENDING_CANCELLABLE);
       }
       eventParticipantRepository.delete(participant);
    }


    //호스트가 승인된 참가자를 삭제합니다.
    //(이전에는 @Transactional 이 없어 event.getHost() 에서 LazyInitializationException 이 나고 500 이 되었습니다)
    @Transactional
    public void deleteParticipant(Long eventId,
                                  Long participantUserId,
                                  String email) {

        Event event = getEvent(eventId);
        requireHost(event, email);

        EventParticipant participant = eventParticipantRepository
                .findByUserUserIdAndEventEventId(participantUserId, eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));

        if (participant.getStatus() != ParticipantStatus.APPROVED) {
            throw new BadRequestException(ErrorCode.ONLY_APPROVED_REMOVABLE);
        }

        eventParticipantRepository.delete(participant);
    }

    @Transactional
    public void leaveEvent(Long eventId, String email) {
        removeParticipant(eventId,email);
    }

    private EventParticipant getApprovedParticipant(Long eventId, String email) {
        EventParticipant participant = eventParticipantRepository
                .findByUserEmailAndEventEventId(email, eventId)
                .orElseThrow(() -> new BadRequestException(ErrorCode.PARTICIPANT_NOT_FOUND));
        if(participant.getStatus() != ParticipantStatus.APPROVED) {
            throw new BadRequestException(ErrorCode.NOT_APPROVED_PARTICIPANT);
        }
        return participant;
    }

    private void removeParticipant(Long eventId, String email) {
        EventParticipant participant = getApprovedParticipant(eventId, email);
        eventParticipantRepository.delete(participant);
    }

    @Transactional(readOnly = true)
    public List<ParticipantResponse> getParticipants(String hostEmail, Long eventId) {
        Event event = getEvent(eventId);

        //호스트만 요청 리스트를 볼 수 있음
        requireHost(event, hostEmail);

       return eventParticipantRepository.findByEvent(event).stream()
               .map(p -> ParticipantResponse.builder()
                       .participantId(p.getParticipantId())
                       .userId(p.getUser().getUserId())
                       .userName(p.getUser().getUserName())
                       .status(p.getStatus())
                       .requestedAt(p.getRequestedAt())
                       .build())
               .toList();
    }


}
