package com.social.gatherly.service;

import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.dto.inquiry.InquiryCreateRequest;
import com.social.gatherly.dto.inquiry.InquiryReplyRequest;
import com.social.gatherly.dto.inquiry.InquiryResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.EventNotFoundException;
import com.social.gatherly.exception.InquiryNotFoundException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.AdminSpecifications;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

//문의 (유저: 작성/내 목록/상세/삭제, 관리자: 목록/상세/답변/상태 변경/삭제)
@Service
@RequiredArgsConstructor
public class InquiryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final InquiryRepository inquiryRepository;
    private final UsersRepository usersRepository;
    private final EventRepository eventRepository;
    private final PublicUrlResolver publicUrlResolver;

    static Pageable pageable(int page, int size) {
        if (page < 0) {
            throw new BadRequestException(ErrorCode.INVALID_PAGE);
        }
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "createdAt", "inquiryId"));
    }

    private InquiryResponse toResponse(Inquiry inquiry) {
        return InquiryResponse.from(inquiry, publicUrlResolver.baseUrl());
    }

    //---- 유저 ----

    @Transactional
    public InquiryResponse create(String email, InquiryCreateRequest request) {
        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("유저가 없습니다"));

        Inquiry inquiry = new Inquiry();
        inquiry.setUser(user);
        inquiry.setCategory(request.getCategory());
        inquiry.setSubject(request.getSubject().trim());
        inquiry.setMessage(request.getMessage().trim());
        inquiry.setStatus(InquiryStatus.OPEN);

        if (request.getEventId() != null) {
            Event event = eventRepository.findById(request.getEventId())
                    .orElseThrow(() -> new EventNotFoundException("이벤트가 없습니다"));
            inquiry.setEvent(event);
            //이벤트가 나중에 삭제되어도 어떤 이벤트에 대한 문의였는지 남깁니다
            String title = event.getTitle() == null ? null : event.getTitle().trim();
            inquiry.setEventTitle(title != null && title.length() > 100 ? title.substring(0, 100) : title);
        }
        return toResponse(inquiryRepository.save(inquiry));
    }

    @Transactional(readOnly = true)
    public PageResponse<InquiryResponse> getMine(String email, int page, int size) {
        Page<Inquiry> inquiries = inquiryRepository.findByUserEmail(email, pageable(page, size));
        return PageResponse.of(inquiries, this::toResponse);
    }

    //다른 유저의 문의는 존재 여부도 알려주지 않도록 404 로 응답합니다
    @Transactional(readOnly = true)
    public InquiryResponse getMine(String email, Long inquiryId) {
        return toResponse(findOwn(email, inquiryId));
    }

    //아직 처리되지 않은(OPEN) 내 문의만 삭제할 수 있습니다
    //상태 확인과 삭제를 조건부 DELETE 한 문장으로 합니다: 관리자가 같은 순간 답변/상태 변경을 하면
    //확인 후 삭제 사이에 상태가 바뀌어 답변된 문의가 지워질 수 있었습니다.
    @Transactional
    public void deleteMine(String email, Long inquiryId) {
        Inquiry inquiry = findOwn(email, inquiryId);
        int deleted = inquiryRepository.deleteIfStatus(inquiryId, inquiry.getUser().getUserId(), InquiryStatus.OPEN);
        if (deleted == 0) {
            throw new ConflictException(ErrorCode.INQUIRY_NOT_OPEN);
        }
    }

    private Inquiry findOwn(String email, Long inquiryId) {
        return inquiryRepository.findByInquiryIdAndUserEmail(inquiryId, email)
                .orElseThrow(() -> new InquiryNotFoundException("문의가 없습니다"));
    }

    //---- 관리자 ----

    @Transactional(readOnly = true)
    public PageResponse<InquiryResponse> search(int page, int size, InquiryStatus status,
                                                InquiryCategory category, String keyword) {
        Page<Inquiry> inquiries = inquiryRepository.findAll(
                AdminSpecifications.inquiries(keyword, status, category), pageable(page, size));
        return PageResponse.of(inquiries, this::toResponse);
    }

    @Transactional(readOnly = true)
    public InquiryResponse get(Long inquiryId) {
        return toResponse(find(inquiryId));
    }

    @Transactional
    public InquiryResponse reply(Long inquiryId, InquiryReplyRequest request) {
        Inquiry inquiry = find(inquiryId);
        inquiry.setAdminReply(request.getReply().trim());
        inquiry.setRepliedAt(LocalDateTime.now());
        inquiry.setStatus(request.getStatus() != null ? request.getStatus() : InquiryStatus.RESOLVED);
        return toResponse(inquiryRepository.saveAndFlush(inquiry));
    }

    @Transactional
    public InquiryResponse changeStatus(Long inquiryId, InquiryStatus status) {
        Inquiry inquiry = find(inquiryId);
        inquiry.setStatus(status);
        return toResponse(inquiryRepository.saveAndFlush(inquiry));
    }

    @Transactional
    public void delete(Long inquiryId) {
        inquiryRepository.delete(find(inquiryId));
    }

    private Inquiry find(Long inquiryId) {
        return inquiryRepository.findWithUserByInquiryId(inquiryId)
                .orElseThrow(() -> new InquiryNotFoundException("문의가 없습니다"));
    }
}
