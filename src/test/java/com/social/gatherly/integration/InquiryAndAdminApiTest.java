package com.social.gatherly.integration;

import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//문의 API 소유권 / 관리자 API 권한 / 입력 검증 테스트
@AutoConfigureMockMvc
class InquiryAndAdminApiTest extends H2IntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired TestData data;
    @Autowired InquiryRepository inquiryRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    //---- 관리자 API: USER 는 모두 403 ----

    @Test
    @WithMockUser(username = "user@test.com", roles = "USER")
    void normalUser_getsForbiddenOnEveryAdminEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users/0")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users/1/detail")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users/1/delete-preview")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/users/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/users/1")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/events/0")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/events/1/detail")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/events/1/delete-preview")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/events/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/events/1")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/inquiries/0")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/inquiries/1/detail")).andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/inquiries/1/reply").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/inquiries/1/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/inquiries/1")).andExpect(status().isForbidden());
    }

    @Test
    void anonymous_getsForbiddenOnInquiries() throws Exception {
        mockMvc.perform(get("/api/inquiries/my/0")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    //---- 유저 문의 ----

    @Test
    @WithMockUser(username = "owner@test.com", roles = "USER")
    void user_createsAndReadsOwnInquiry_withEventSnapshot() throws Exception {
        Users owner = data.user("owner@test.com", Role.USER);
        Event event = data.event(data.user("host@test.com", Role.USER), "Concert");

        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"EVENT\",\"eventId\":" + event.getEventId()
                                + ",\"subject\":\"  Refund? \",\"message\":\"Can I get a refund?\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.subject").value("Refund?"))
                .andExpect(jsonPath("$.eventTitle").value("Concert"))
                .andExpect(jsonPath("$.userId").value(owner.getUserId()))
                .andExpect(content().string(not(containsString("password"))));

        mockMvc.perform(get("/api/inquiries/my/0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.content[0].category").value("EVENT"));
    }

    @Test
    @WithMockUser(username = "intruder@test.com", roles = "USER")
    void user_cannotReadOrDeleteSomeoneElsesInquiry() throws Exception {
        Users owner = data.user("owner@test.com", Role.USER);
        data.user("intruder@test.com", Role.USER);
        Inquiry inquiry = data.inquiry(owner, null, InquiryStatus.OPEN);

        mockMvc.perform(get("/api/inquiries/" + inquiry.getInquiryId())).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/inquiries/" + inquiry.getInquiryId())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/inquiries/my/0")).andExpect(jsonPath("$.total").value(0));
        assertThat(inquiryRepository.findById(inquiry.getInquiryId())).isPresent();
    }

    @Test
    @WithMockUser(username = "owner@test.com", roles = "USER")
    void user_canDeleteOnlyOpenInquiry() throws Exception {
        Users owner = data.user("owner@test.com", Role.USER);
        Inquiry open = data.inquiry(owner, null, InquiryStatus.OPEN);
        Inquiry inProgress = data.inquiry(owner, null, InquiryStatus.IN_PROGRESS);

        mockMvc.perform(delete("/api/inquiries/" + inProgress.getInquiryId())).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/inquiries/" + open.getInquiryId())).andExpect(status().isOk());
        assertThat(inquiryRepository.findById(open.getInquiryId())).isEmpty();
        assertThat(inquiryRepository.findById(inProgress.getInquiryId())).isPresent();
    }

    @Test
    @WithMockUser(username = "owner@test.com", roles = "USER")
    void inquiryValidation_returnsBadRequestInErrorFormat() throws Exception {
        data.user("owner@test.com", Role.USER);
        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"BUG\",\"subject\":\"  \",\"message\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.timestamp").exists());

        String tooLong = "a".repeat(2001);
        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"BUG\",\"subject\":\"s\",\"message\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"NOPE\",\"subject\":\"s\",\"message\":\"m\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"EVENT\",\"eventId\":999999,\"subject\":\"s\",\"message\":\"m\"}"))
                .andExpect(status().isNotFound());
    }

    //---- 관리자 문의 처리 ----

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    void admin_listsFiltersRepliesChangesStatusAndDeletes() throws Exception {
        Users owner = data.user("owner@test.com", Role.USER);
        Inquiry first = data.inquiry(owner, null, InquiryStatus.OPEN);
        data.inquiry(owner, null, InquiryStatus.RESOLVED);

        mockMvc.perform(get("/api/admin/inquiries/0").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.content[0].userEmail").value("owner@test.com"));

        mockMvc.perform(patch("/api/admin/inquiries/" + first.getInquiryId() + "/reply")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reply\":\"We are on it\",\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adminReply").value("We are on it"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.repliedAt").exists());

        mockMvc.perform(patch("/api/admin/inquiries/" + first.getInquiryId() + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        mockMvc.perform(patch("/api/admin/inquiries/" + first.getInquiryId() + "/reply")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reply\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/admin/inquiries/" + first.getInquiryId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/inquiries/" + first.getInquiryId() + "/detail")).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    void admin_dashboardAndListsNeverExposePasswords() throws Exception {
        data.user("admin@test.com", Role.ADMIN);
        Users host = data.user("host@test.com", Role.USER);
        data.event(host, "Concert");

        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(2))
                .andExpect(jsonPath("$.newEvents7Days").value(1))
                .andExpect(jsonPath("$.eventsPerCategory.length()").value(10))
                .andExpect(jsonPath("$.latestEvents[0].title").value("Concert"))
                .andExpect(content().string(not(containsString("password"))));

        mockMvc.perform(get("/api/admin/events/0").param("keyword", "conc").param("status", "UPCOMING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.content[0].hostEmail").value("host@test.com"));

        mockMvc.perform(get("/api/admin/events/0").param("status", "ENDED"))
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(get("/api/admin/users/" + host.getUserId() + "/detail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hostedEvents").value(1))
                .andExpect(content().string(not(containsString("password"))));
    }

    @Test
    @WithMockUser(username = "admin@test.com", roles = "ADMIN")
    void admin_userUpdate_validatesAndRejectsDuplicateEmail() throws Exception {
        data.user("admin@test.com", Role.ADMIN);
        Users a = data.user("a@test.com", Role.USER);
        data.user("b@test.com", Role.USER);

        mockMvc.perform(put("/api/admin/users/" + a.getUserId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userName\":\"Al\",\"email\":\"not-an-email\",\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/admin/users/" + a.getUserId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userName\":\"Al\",\"email\":\"B@test.com\",\"role\":\"USER\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/admin/users/" + a.getUserId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userName\":\"Alice\",\"email\":\"alice@test.com\",\"userPhone\":\"010-1111-2222\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userName").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice@test.com"))
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mockMvc.perform(get("/api/admin/users/999999/detail")).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/admin/events/999999")).andExpect(status().isNotFound());
    }
}
