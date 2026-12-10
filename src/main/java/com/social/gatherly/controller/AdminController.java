package com.social.gatherly.controller;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.EventStatusFilter;
import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.ProviderFilter;
import com.social.gatherly.dto.admin.AdminDashboardResponse;
import com.social.gatherly.dto.admin.AdminEventResponse;
import com.social.gatherly.dto.admin.AdminEventUpdateRequest;
import com.social.gatherly.dto.admin.AdminUserDetailResponse;
import com.social.gatherly.dto.admin.AdminUserResponse;
import com.social.gatherly.dto.admin.AdminUserUpdateRequest;
import com.social.gatherly.dto.admin.DeletePreviewResponse;
import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.dto.inquiry.InquiryReplyRequest;
import com.social.gatherly.dto.inquiry.InquiryResponse;
import com.social.gatherly.dto.inquiry.InquiryStatusRequest;
import com.social.gatherly.service.AdminService;
import com.social.gatherly.service.DeletionService;
import com.social.gatherly.service.InquiryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

//관리자 전용 API (ROLE_ADMIN 만 접근 가능)
//SecurityConfiguration 의 /api/admin/** hasRole("ADMIN") 과 이중으로 확인합니다
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService adminService;
    private final DeletionService deletionService;
    private final InquiryService inquiryService;

    //대시보드 통계
    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> dashboard() {
        return ResponseEntity.ok(adminService.getDashboard());
    }

    //---- 유저 ----

    //유저 목록
    //예: GET /api/admin/users/0?provider=SOCIAL&keyword=kim&size=10
    @GetMapping("/users/{page}")
    public ResponseEntity<PageResponse<AdminUserResponse>> users(
            @PathVariable int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "ALL") ProviderFilter provider,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(adminService.getUsers(page, size, provider, keyword));
    }

    @GetMapping("/users/{userId}/detail")
    public ResponseEntity<AdminUserDetailResponse> user(@PathVariable Long userId) {
        return ResponseEntity.ok(adminService.getUser(userId));
    }

    @PutMapping("/users/{userId}")
    public ResponseEntity<AdminUserDetailResponse> updateUser(@PathVariable Long userId,
                                                              @Valid @RequestBody AdminUserUpdateRequest request,
                                                              Authentication authentication) {
        return ResponseEntity.ok(adminService.updateUser(userId, request, authentication.getName()));
    }

    //삭제 전 확인용: 함께 삭제되는 이벤트/이미지/참가자/문의 수
    @GetMapping("/users/{userId}/delete-preview")
    public ResponseEntity<DeletePreviewResponse> userDeletePreview(@PathVariable Long userId) {
        return ResponseEntity.ok(deletionService.previewUser(userId));
    }

    @DeleteMapping("/users/{userId}")
    public ResponseEntity<String> deleteUser(@PathVariable Long userId, Authentication authentication) {
        adminService.deleteUser(userId, authentication.getName());
        return ResponseEntity.ok("유저가 삭제되었습니다");
    }

    //---- 이벤트 ----

    //예: GET /api/admin/events/0?keyword=run&category=SPORTS&status=UPCOMING&size=10
    @GetMapping("/events/{page}")
    public ResponseEntity<PageResponse<AdminEventResponse>> events(
            @PathVariable int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) EventCategory category,
            @RequestParam(defaultValue = "ALL") EventStatusFilter status
    ) {
        return ResponseEntity.ok(adminService.getEvents(page, size, keyword, category, status));
    }

    @GetMapping("/events/{eventId}/detail")
    public ResponseEntity<AdminEventResponse> event(@PathVariable Long eventId) {
        return ResponseEntity.ok(adminService.getEvent(eventId));
    }

    @PutMapping("/events/{eventId}")
    public ResponseEntity<AdminEventResponse> updateEvent(@PathVariable Long eventId,
                                                          @Valid @RequestBody AdminEventUpdateRequest request) {
        return ResponseEntity.ok(adminService.updateEvent(eventId, request));
    }

    @GetMapping("/events/{eventId}/delete-preview")
    public ResponseEntity<DeletePreviewResponse> eventDeletePreview(@PathVariable Long eventId) {
        return ResponseEntity.ok(deletionService.previewEvent(eventId));
    }

    @DeleteMapping("/events/{eventId}")
    public ResponseEntity<String> deleteEvent(@PathVariable Long eventId) {
        adminService.deleteEvent(eventId);
        return ResponseEntity.ok("이벤트가 삭제되었습니다");
    }

    //---- 문의 ----

    //예: GET /api/admin/inquiries/0?status=OPEN&category=BUG&keyword=login
    @GetMapping("/inquiries/{page}")
    public ResponseEntity<PageResponse<InquiryResponse>> inquiries(
            @PathVariable int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) InquiryStatus status,
            @RequestParam(required = false) InquiryCategory category,
            @RequestParam(required = false) String keyword
    ) {
        return ResponseEntity.ok(inquiryService.search(page, size, status, category, keyword));
    }

    @GetMapping("/inquiries/{inquiryId}/detail")
    public ResponseEntity<InquiryResponse> inquiry(@PathVariable Long inquiryId) {
        return ResponseEntity.ok(inquiryService.get(inquiryId));
    }

    @PatchMapping("/inquiries/{inquiryId}/reply")
    public ResponseEntity<InquiryResponse> reply(@PathVariable Long inquiryId,
                                                 @Valid @RequestBody InquiryReplyRequest request) {
        return ResponseEntity.ok(inquiryService.reply(inquiryId, request));
    }

    @PatchMapping("/inquiries/{inquiryId}/status")
    public ResponseEntity<InquiryResponse> changeStatus(@PathVariable Long inquiryId,
                                                        @Valid @RequestBody InquiryStatusRequest request) {
        return ResponseEntity.ok(inquiryService.changeStatus(inquiryId, request.getStatus()));
    }

    @DeleteMapping("/inquiries/{inquiryId}")
    public ResponseEntity<String> deleteInquiry(@PathVariable Long inquiryId) {
        inquiryService.delete(inquiryId);
        return ResponseEntity.ok("문의가 삭제되었습니다");
    }
}
