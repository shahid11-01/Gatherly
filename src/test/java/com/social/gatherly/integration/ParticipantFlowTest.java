package com.social.gatherly.integration;

import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventParticipant;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.CodedError;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.ForbiddenException;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.service.EventParticipantService;
import com.social.gatherly.service.EventService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//참가자 승인/거절/삭제 흐름 (테스트 메서드에 트랜잭션이 없으므로 컨트롤러에서 부르는 것과 같은 조건입니다:
//spring.jpa.open-in-view=false 라 서비스 트랜잭션 밖에서는 LAZY 연관을 읽을 수 없습니다)
class ParticipantFlowTest extends H2IntegrationTest {

    @Autowired TestData data;
    @Autowired EventParticipantService participantService;
    @Autowired EventService eventService;
    @Autowired EventParticipantRepository participantRepository;
    @Autowired EventRepository eventRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    private static ErrorCode codeOf(Throwable e) {
        return ((CodedError) e).getErrorCode();
    }

    private EventParticipant reload(Users user, Event event) {
        return participantRepository.findByUserUserIdAndEventEventId(user.getUserId(), event.getEventId()).orElseThrow();
    }

    //6번: 승인된 참가자 삭제 (이전에는 LazyInitializationException 으로 500 이 났습니다)
    @Test
    void host_canRemoveApprovedParticipant_andCountDrops() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.APPROVED);
        assertThat(eventService.getEvent(event.getEventId(), host.getEmail()).getParticipantCount()).isEqualTo(1);

        participantService.deleteParticipant(event.getEventId(), guest.getUserId(), host.getEmail());

        assertThat(participantRepository.findByUserUserIdAndEventEventId(guest.getUserId(), event.getEventId())).isEmpty();
        assertThat(eventRepository.findById(event.getEventId())).isPresent();
        assertThat(eventService.getEvent(event.getEventId(), host.getEmail()).getParticipantCount()).isZero();
        assertThat(participantService.getParticipants(host.getEmail(), event.getEventId())).isEmpty();
    }

    @Test
    void nonHost_cannotRemoveParticipant() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Users other = data.user("other@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.APPROVED);

        assertThatThrownBy(() -> participantService.deleteParticipant(event.getEventId(), guest.getUserId(), other.getEmail()))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.NOT_EVENT_HOST));
        assertThat(reload(guest, event).getStatus()).isEqualTo(ParticipantStatus.APPROVED);
    }

    @Test
    void approvedParticipant_canLeaveEvent() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.APPROVED);

        participantService.leaveEvent(event.getEventId(), guest.getEmail());

        assertThat(participantRepository.count()).isZero();
    }

    //7번: 거절 -> 다시 승인
    @Test
    void rejectedParticipant_canBeApproved() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.REJECTED);

        participantService.approveRequest(host.getEmail(), event.getEventId(), guest.getUserId());

        EventParticipant participant = reload(guest, event);
        assertThat(participant.getStatus()).isEqualTo(ParticipantStatus.APPROVED);
        assertThat(participant.getApprovedAt()).isNotNull();
    }

    @Test
    void pendingParticipant_canBeApproved() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.PENDING);

        participantService.approveRequest(host.getEmail(), event.getEventId(), guest.getUserId());

        assertThat(reload(guest, event).getStatus()).isEqualTo(ParticipantStatus.APPROVED);
    }

    //정원이 가득 차면 거절 상태에서도 승인할 수 없습니다
    @Test
    void approve_isRefused_whenEventIsFull() {
        Users host = data.user("host@test.com", Role.USER);
        Users first = data.user("first@test.com", Role.USER);
        Users rejected = data.user("rejected@test.com", Role.USER);
        Event event = data.event(host, "Small");
        event.setMaxParticipants(1);
        eventRepository.save(event);
        data.participant(first, event, ParticipantStatus.APPROVED);
        data.participant(rejected, event, ParticipantStatus.REJECTED);

        assertThatThrownBy(() -> participantService.approveRequest(host.getEmail(), event.getEventId(), rejected.getUserId()))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.EVENT_FULL));
        assertThat(reload(rejected, event).getStatus()).isEqualTo(ParticipantStatus.REJECTED);
    }

    @Test
    void approve_alreadyApproved_isConflict() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.APPROVED);

        assertThatThrownBy(() -> participantService.approveRequest(host.getEmail(), event.getEventId(), guest.getUserId()))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.ALREADY_APPROVED));
    }

    @Test
    void nonHost_cannotApprove() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.REJECTED);

        assertThatThrownBy(() -> participantService.approveRequest(guest.getEmail(), event.getEventId(), guest.getUserId()))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.NOT_EVENT_HOST));
        assertThat(reload(guest, event).getStatus()).isEqualTo(ParticipantStatus.REJECTED);
    }

    @Test
    void host_cannotRequestToJoinOwnEvent() {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");

        assertThatThrownBy(() -> participantService.joinRequest(host.getEmail(), event.getEventId()))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo(ErrorCode.HOST_CANNOT_REQUEST));
    }

    //동시에 여러 명을 승인해도 정원(1명)을 넘지 않습니다 (이벤트 행 비관적 락)
    @Test
    void concurrentApprovals_neverExceedCapacity() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "OneSeat");
        event.setMaxParticipants(1);
        eventRepository.save(event);
        List<Users> guests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Users guest = data.user("guest" + i + "@test.com", Role.USER);
            data.participant(guest, event, i % 2 == 0 ? ParticipantStatus.PENDING : ParticipantStatus.REJECTED);
            guests.add(guest);
        }

        ExecutorService pool = Executors.newFixedThreadPool(guests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (Users guest : guests) {
            Callable<Boolean> task = () -> {
                start.await();
                try {
                    participantService.approveRequest(host.getEmail(), event.getEventId(), guest.getUserId());
                    return true;
                } catch (RuntimeException e) {
                    //EVENT_FULL (또는 H2 락 대기 시간 초과): 어느 쪽이든 승인되지 않아야 합니다
                    return false;
                }
            };
            results.add(pool.submit(task));
        }
        start.countDown();
        int approved = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) approved++;
        }
        pool.shutdown();

        assertThat(approved).isEqualTo(1);
        assertThat(participantRepository.countByEventEventIdAndStatus(event.getEventId(), ParticipantStatus.APPROVED))
                .isEqualTo(1);
    }
}
