package com.social.gatherly.integration;

import com.social.gatherly.Enum.EventStatusFilter;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.ProviderFilter;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.service.AdminService;
import com.social.gatherly.service.EventParticipantService;
import com.social.gatherly.service.EventService;
import com.social.gatherly.service.InquiryService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import org.assertj.core.api.SoftAssertions;

//N+1 회귀 테스트: 엔드포인트(서비스 메서드)마다 실행되는 SQL 수를 Hibernate 통계로 셉니다.
//이벤트/이미지/참가자/문의 수를 늘려도 쿼리 수가 늘지 않아야 합니다.
class QueryCountTest extends H2IntegrationTest {

    private static final int EVENTS = 12;
    private static final int GUESTS = 6;

    @Autowired TestData data;
    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired EventService eventService;
    @Autowired EventParticipantService participantService;
    @Autowired AdminService adminService;
    @Autowired InquiryService inquiryService;

    private Users host;
    private Event firstEvent;
    //모든 엔드포인트의 수를 출력한 뒤 한 번에 검사합니다
    private final SoftAssertions softly = new SoftAssertions();

    @BeforeEach
    void seed() {
        host = data.user("host@test.com", Role.USER);
        List<Users> guests = new ArrayList<>();
        for (int g = 0; g < GUESTS; g++) {
            guests.add(data.user("guest" + g + "@test.com", Role.USER));
        }
        for (int e = 0; e < EVENTS; e++) {
            //호스트가 여럿이어야 host 로딩의 N+1 이 드러납니다
            Users eventHost = e % 2 == 0 ? host : guests.get(e % GUESTS);
            Event event = data.event(eventHost, "Event " + e);
            data.image(event, IMAGE_DIR, "a" + e + ".png");
            data.image(event, IMAGE_DIR, "b" + e + ".png");
            for (int g = 0; g < GUESTS; g++) {
                if (guests.get(g) != eventHost) {
                    data.participant(guests.get(g), event, g % 2 == 0 ? ParticipantStatus.APPROVED : ParticipantStatus.PENDING);
                }
            }
            data.inquiry(guests.get(e % GUESTS), event, InquiryStatus.OPEN);
            if (e == 0) {
                firstEvent = event;
            }
        }
    }

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    private long count(Runnable action) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        action.run();
        return statistics.getPrepareStatementCount();
    }

    private void report(String name, long queries, long max) {
        System.out.printf("[query-count] %-40s %3d queries (max %d)%n", name, queries, max);
        softly.assertThat(queries).as(name).isLessThanOrEqualTo(max);
    }

    @Test
    void eventEndpoints_useConstantNumberOfQueries() {
        report("GET /api/event/eventAll/0", count(() -> eventService.getEvents(0, null)), 6);
        report("GET /api/event/featured/0", count(() -> eventService.getFeatured(0)), 6);
        report("GET /api/event/nearby/0", count(() -> eventService.getNearby(0)), 6);
        report("GET /api/event/hosted/0", count(() -> eventService.getHosted("host@test.com", 0)), 7);
        report("GET /api/event/joined/0", count(() -> eventService.getJoined("guest0@test.com", 0)), 6);
        report("GET /api/event/{id}", count(() -> eventService.getEvent(firstEvent.getEventId(), "guest0@test.com")), 5);
        report("GET /api/participant/participants/{id}",
                count(() -> participantService.getParticipants("host@test.com", firstEvent.getEventId())), 3);
        softly.assertAll();
    }

    @Test
    void adminEndpoints_useConstantNumberOfQueries() {
        report("GET /api/admin/events/0",
                count(() -> adminService.getEvents(0, 20, null, null, EventStatusFilter.ALL)), 6);
        report("GET /api/admin/users/0", count(() -> adminService.getUsers(0, 20, ProviderFilter.ALL, "")), 3);
        report("GET /api/admin/inquiries/0", count(() -> inquiryService.search(0, 20, null, null, null)), 5);
        report("GET /api/admin/dashboard", count(() -> adminService.getDashboard()), 26);
        softly.assertAll();
    }
}
