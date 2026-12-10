package com.social.gatherly.integration;

import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.dto.EventRequestDto;
import com.social.gatherly.dto.SignUpRequestDto;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.CodedError;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.DuplicateEmailException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.UsersRepository;
import com.social.gatherly.service.EventParticipantService;
import com.social.gatherly.service.EventService;
import com.social.gatherly.service.UserService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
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

//참가 신청 / 가입 동시성 테스트 (인메모리 H2, 실제 DB 를 건드리지 않습니다).
//여러 스레드가 CountDownLatch 로 동시에 출발해서, 각자 자기 트랜잭션으로 서비스 메서드를 호출합니다.
class ParticipantConcurrencyTest extends H2IntegrationTest {

    @Autowired TestData data;
    @Autowired EventParticipantService participantService;
    @Autowired EventService eventService;
    @Autowired UserService userService;
    @Autowired EventParticipantRepository participantRepository;
    @Autowired UsersRepository usersRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    //결과: 성공이면 null, 실패면 던진 예외
    private static List<Throwable> runConcurrently(List<Callable<?>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (Callable<?> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        task.call();
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Throwable> outcomes = new ArrayList<>();
            for (Future<Throwable> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private static long successes(List<Throwable> outcomes) {
        return outcomes.stream().filter(o -> o == null).count();
    }

    //실패는 모두 정해진 에러 코드여야 합니다 (500 이 되는 예외나 다른 코드가 섞이면 안 됨)
    private static void assertFailuresAre(List<Throwable> outcomes, Class<? extends Throwable> type, ErrorCode code) {
        outcomes.stream().filter(o -> o != null).forEach(o -> {
            assertThat(o).isInstanceOf(type);
            assertThat(((CodedError) o).getErrorCode()).isEqualTo(code);
        });
    }

    private Event eventWithCapacity(Users host, int max) {
        Event event = data.event(host, "Party");
        event.setMaxParticipants(max);
        return data.saveEvent(event);
    }

    private long approvedCount(Event event) {
        return participantRepository.countByEventEventIdAndStatus(event.getEventId(), ParticipantStatus.APPROVED);
    }

    //(a) 남은 자리 2개에 승인 5건이 동시에 들어오면 정확히 2건만 성공
    @RepeatedTest(3)
    void fiveSimultaneousApprovals_withTwoSlotsLeft_exactlyTwoSucceed() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = eventWithCapacity(host, 5);
        for (int i = 0; i < 3; i++) {
            data.participant(data.user("approved" + i + "@test.com", Role.USER), event, ParticipantStatus.APPROVED);
        }
        List<Callable<?>> approvals = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Users pending = data.user("pending" + i + "@test.com", Role.USER);
            data.participant(pending, event, ParticipantStatus.PENDING);
            approvals.add(() -> {
                participantService.approveRequest("host@test.com", event.getEventId(), pending.getUserId());
                return null;
            });
        }

        List<Throwable> outcomes = runConcurrently(approvals);

        assertThat(successes(outcomes)).isEqualTo(2);
        assertFailuresAre(outcomes, BadRequestException.class, ErrorCode.EVENT_FULL);
        assertThat(approvedCount(event)).isEqualTo(5);
    }

    //(b) 같은 유저가 같은 이벤트에 참가 요청 5건을 동시에 보내면 행은 정확히 1개
    @RepeatedTest(3)
    void sameUserFiveSimultaneousJoins_createsExactlyOneRequest() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = eventWithCapacity(host, 10);
        List<Callable<?>> joins = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            joins.add(() -> {
                participantService.joinRequest("guest@test.com", event.getEventId());
                return null;
            });
        }

        List<Throwable> outcomes = runConcurrently(joins);

        assertThat(successes(outcomes)).isEqualTo(1);
        assertFailuresAre(outcomes, BadRequestException.class, ErrorCode.ALREADY_REQUESTED);
        assertThat(participantRepository.findByUserUserIdAndEventEventId(guest.getUserId(), event.getEventId()))
                .get().extracting("status").isEqualTo(ParticipantStatus.PENDING);
        assertThat(participantRepository.countByEventEventId(event.getEventId())).isEqualTo(1);
    }

    //(c) 정원 근처에서 거절된 유저 4명을 동시에 다시 승인하면 남은 자리 수만큼만 성공
    @RepeatedTest(3)
    void simultaneousReApprovalOfRejectedUsers_nearLimit_neverExceedsCapacity() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = eventWithCapacity(host, 4);
        for (int i = 0; i < 2; i++) {
            data.participant(data.user("approved" + i + "@test.com", Role.USER), event, ParticipantStatus.APPROVED);
        }
        List<Callable<?>> reApprovals = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Users rejected = data.user("rejected" + i + "@test.com", Role.USER);
            data.participant(rejected, event, ParticipantStatus.REJECTED);
            reApprovals.add(() -> {
                participantService.approveRequest("host@test.com", event.getEventId(), rejected.getUserId());
                return null;
            });
        }

        List<Throwable> outcomes = runConcurrently(reApprovals);

        assertThat(successes(outcomes)).isEqualTo(2);
        assertFailuresAre(outcomes, BadRequestException.class, ErrorCode.EVENT_FULL);
        assertThat(approvedCount(event)).isEqualTo(4);
        assertThat(participantRepository.countByEventEventIdAndStatus(event.getEventId(), ParticipantStatus.REJECTED))
                .isEqualTo(2);
    }

    //(d) 같은 이메일로 동시에 가입하면 계정은 정확히 1개, 나머지는 EMAIL_ALREADY_EXISTS (500/DATA_CONFLICT 아님)
    @RepeatedTest(3)
    void simultaneousSignupWithSameEmail_createsExactlyOneAccount() throws Exception {
        List<Callable<?>> signups = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int n = i;
            signups.add(() -> {
                SignUpRequestDto request = new SignUpRequestDto();
                request.setUserName("same " + n);
                request.setEmail("same@test.com");
                request.setPassword("password-" + n);
                userService.signUp(request);
                return null;
            });
        }

        List<Throwable> outcomes = runConcurrently(signups);

        assertThat(successes(outcomes)).isEqualTo(1);
        assertFailuresAre(outcomes, DuplicateEmailException.class, ErrorCode.EMAIL_ALREADY_EXISTS);
        assertThat(usersRepository.findAll().stream().filter(u -> u.getEmail().equals("same@test.com")).count())
                .isEqualTo(1);
    }

    //취소와 승인이 동시에 오면 둘 중 하나만 적용됩니다 (이전: 승인된 참가자가 취소로 지워지거나 500)
    @RepeatedTest(5)
    void cancelAndApproveAtTheSameTime_oneWinsCleanly() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = eventWithCapacity(host, 5);
        data.participant(guest, event, ParticipantStatus.PENDING);

        List<Throwable> outcomes = runConcurrently(List.of(
                () -> {
                    participantService.cancelRequest(event.getEventId(), "guest@test.com");
                    return null;
                },
                () -> {
                    participantService.approveRequest("host@test.com", event.getEventId(), guest.getUserId());
                    return null;
                }));

        Throwable cancel = outcomes.get(0);
        Throwable approve = outcomes.get(1);
        var row = participantRepository.findByUserUserIdAndEventEventId(guest.getUserId(), event.getEventId());
        if (cancel == null) {
            //취소가 먼저: 행이 없고 승인은 PARTICIPANT_NOT_FOUND
            assertThat(row).isEmpty();
            assertThat(approve).isInstanceOf(BadRequestException.class);
            assertThat(((CodedError) approve).getErrorCode()).isEqualTo(ErrorCode.PARTICIPANT_NOT_FOUND);
        } else {
            //승인이 먼저: 승인된 상태로 남고 취소는 ONLY_PENDING_CANCELLABLE
            assertThat(approve).isNull();
            assertThat(row).get().extracting("status").isEqualTo(ParticipantStatus.APPROVED);
            assertThat(cancel).isInstanceOf(BadRequestException.class);
            assertThat(((CodedError) cancel).getErrorCode()).isEqualTo(ErrorCode.ONLY_PENDING_CANCELLABLE);
        }
    }

    //정원이 찬 이벤트에 참가 요청: 409 JOIN_EVENT_FULL, 행이 생기지 않음
    @Test
    void joinFullEvent_isRejectedWithJoinEventFull() {
        Users host = data.user("host@test.com", Role.USER);
        data.user("late@test.com", Role.USER);
        Event event = eventWithCapacity(host, 1);
        data.participant(data.user("first@test.com", Role.USER), event, ParticipantStatus.APPROVED);

        assertThatThrownBy(() -> participantService.joinRequest("late@test.com", event.getEventId()))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((CodedError) e).getErrorCode()).isEqualTo(ErrorCode.JOIN_EVENT_FULL);
        assertThat(participantRepository.countByEventEventId(event.getEventId())).isEqualTo(1);
    }

    //호스트가 정원을 승인된 수보다 작게 바꿀 수 없음 (승인과 같은 락으로 확인)
    @Test
    void hostCannotLowerCapacityBelowApprovedCount() {
        Users host = data.user("host@test.com", Role.USER);
        Event event = eventWithCapacity(host, 3);
        data.participant(data.user("a@test.com", Role.USER), event, ParticipantStatus.APPROVED);
        data.participant(data.user("b@test.com", Role.USER), event, ParticipantStatus.APPROVED);

        EventRequestDto request = new EventRequestDto();
        request.setTitle("Party");
        request.setDescription("description");
        request.setStartDate(LocalDateTime.now().plusDays(3));
        request.setEndDate(LocalDateTime.now().plusDays(4));
        request.setCategory(event.getCategory());
        request.setMaxParticipants(1);

        assertThatThrownBy(() -> eventService.updateEvent(request, "host@test.com", event.getEventId()))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((CodedError) e).getErrorCode()).isEqualTo(ErrorCode.CAPACITY_BELOW_APPROVED);

        request.setMaxParticipants(2);
        eventService.updateEvent(request, "host@test.com", event.getEventId());
    }
}
