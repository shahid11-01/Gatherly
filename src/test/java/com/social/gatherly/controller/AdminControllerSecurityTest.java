package com.social.gatherly.controller;

import com.social.gatherly.dto.admin.AdminDashboardResponse;
import com.social.gatherly.service.AdminService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//관리자 API / 인증 필요한 API 접근 권한 테스트 (MySQL, Redis 필요)
@SpringBootTest
@AutoConfigureMockMvc
class AdminControllerSecurityTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean AdminService adminService;

    @Test
    void adminDashboard_withoutToken_isForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "USER")
    void adminDashboard_asNormalUser_isForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users/0")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminDashboard_asAdmin_isOk() throws Exception {
        when(adminService.getDashboard()).thenReturn(
                AdminDashboardResponse.builder().totalUsers(3).localUsers(2).socialUsers(1).build());

        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.localUsers").value(2))
                .andExpect(jsonPath("$.socialUsers").value(1));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminUsers_invalidProvider_isBadRequest() throws Exception {
        mockMvc.perform(get("/api/admin/users/0").param("provider", "BOGUS"))
                .andExpect(status().isBadRequest());
    }

    //이전에는 /api/auth/** 전체가 permitAll 이라 토큰 없이 호출하면 NPE 로 500 이 났습니다
    @Test
    void currentUser_withoutToken_isRejectedNot500() throws Exception {
        mockMvc.perform(get("/api/auth/user/me")).andExpect(status().isForbidden());
    }

    //이벤트 이미지 업로드는 로그인한 호스트만 가능해야 합니다
    @Test
    void eventImageUpload_withoutToken_isRejected() throws Exception {
        mockMvc.perform(multipart("/api/event/1/images")).andExpect(status().isForbidden());
    }
}
