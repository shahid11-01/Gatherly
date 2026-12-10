package com.social.gatherly.controller;

import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.dto.inquiry.InquiryCreateRequest;
import com.social.gatherly.dto.inquiry.InquiryResponse;
import com.social.gatherly.service.InquiryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

//유저 문의 API (로그인한 유저 본인의 문의만 다룹니다)
@RestController
@RequestMapping("/api/inquiries")
@RequiredArgsConstructor
public class InquiryController {

    private final InquiryService inquiryService;

    @PostMapping
    public ResponseEntity<InquiryResponse> create(@Valid @RequestBody InquiryCreateRequest request,
                                                  Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(inquiryService.create(authentication.getName(), request));
    }

    //내 문의 목록 (최신순)
    @GetMapping("/my/{page}")
    public ResponseEntity<PageResponse<InquiryResponse>> mine(@PathVariable int page,
                                                              @RequestParam(defaultValue = "10") int size,
                                                              Authentication authentication) {
        return ResponseEntity.ok(inquiryService.getMine(authentication.getName(), page, size));
    }

    //내 문의 상세 (다른 유저의 문의는 404)
    @GetMapping("/{inquiryId}")
    public ResponseEntity<InquiryResponse> detail(@PathVariable Long inquiryId, Authentication authentication) {
        return ResponseEntity.ok(inquiryService.getMine(authentication.getName(), inquiryId));
    }

    //접수(OPEN) 상태의 내 문의만 삭제 가능 (그 외 409)
    @DeleteMapping("/{inquiryId}")
    public ResponseEntity<String> delete(@PathVariable Long inquiryId, Authentication authentication) {
        inquiryService.deleteMine(authentication.getName(), inquiryId);
        return ResponseEntity.ok("문의가 삭제되었습니다");
    }
}
