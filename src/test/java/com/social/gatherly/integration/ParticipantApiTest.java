package com.social.gatherly.integration;

import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//참가자 API 를 HTTP 로 호출: 상태 코드와 에러 응답 형식 { status, message, timestamp, code } 확인
@AutoConfigureMockMvc
class ParticipantApiTest extends H2IntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired TestData data;
    @Autowired EventParticipantRepository participantRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    @Test
    void deleteApprovedParticipant_returns200() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.APPROVED);

        mockMvc.perform(delete("/api/participant/deleteParticipant/{u}/{e}", guest.getUserId(), event.getEventId())
                        .with(user(host.getEmail())))
                .andExpect(status().isOk());
        assertThat(participantRepository.count()).isZero();

        //이벤트 응답의 참가자 수도 0
        mockMvc.perform(get("/api/event/{e}", event.getEventId()).with(user(host.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participantCount").value(0));
    }

    @Test
    void approveRejected_returns200() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.REJECTED);

        mockMvc.perform(patch("/api/participant/approve/{u}/{e}", guest.getUserId(), event.getEventId())
                        .with(user(host.getEmail())))
                .andExpect(status().isOk());
    }

    @Test
    void hostJoinRequest_returnsErrorCode_andKeepsOldFields() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");

        mockMvc.perform(post("/api/participant/join/{e}", event.getEventId()).with(user(host.getEmail())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HOST_CANNOT_REQUEST"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void nonHostApprove_returns403WithCode() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(guest, event, ParticipantStatus.PENDING);

        mockMvc.perform(patch("/api/participant/approve/{u}/{e}", guest.getUserId(), event.getEventId())
                        .with(user(guest.getEmail())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_EVENT_HOST"));
    }

    @Test
    void approveWhenFull_returns400WithCode() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Users first = data.user("first@test.com", Role.USER);
        Users second = data.user("second@test.com", Role.USER);
        Event event = data.event(host, "Small");
        event.setMaxParticipants(1);
        data.saveEvent(event);
        data.participant(first, event, ParticipantStatus.APPROVED);
        data.participant(second, event, ParticipantStatus.REJECTED);

        mockMvc.perform(patch("/api/participant/approve/{u}/{e}", second.getUserId(), event.getEventId())
                        .with(user(host.getEmail())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EVENT_FULL"));
    }
}
