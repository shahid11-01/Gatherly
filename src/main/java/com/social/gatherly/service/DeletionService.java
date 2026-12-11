package com.social.gatherly.service;

import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.dto.admin.DeletePreviewResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.event.ResourceCleanupEvent;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.EventNotFoundException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.EventImageRepository;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

//이벤트 / 유저 삭제 (부모-자식 관계 정리)
//
// Users ─┬─< Event (host_id) ─┬─< EventImageEntity (event_id)  + 디스크 파일 {imageDir}/{eventId}/event/*
//        │                    ├─< EventParticipant (event_id)
//        │                    └─< Inquiry.event (nullable) → 이벤트 삭제 시 null (문의는 남음, eventTitle 보관)
//        ├─< EventParticipant (user_id)
//        ├─< Inquiry (user_id) → 유저 삭제 시 함께 삭제
//        ├── profileImageUrl → 디스크 파일 {imageDir}/user/{userId}/*
//        └── Redis "refresh:{email}"
//
//DB 삭제는 메서드 하나의 트랜잭션에서 FK 순서대로 처리하고,
//디스크 파일과 Redis 토큰은 커밋이 성공한 뒤에만 ResourceCleanupListener 가 지웁니다.
@Slf4j
@Service
@RequiredArgsConstructor
public class DeletionService {

    private final UsersRepository usersRepository;
    private final EventRepository eventRepository;
    private final EventImageRepository eventImageRepository;
    private final EventParticipantRepository participantRepository;
    private final InquiryRepository inquiryRepository;
    private final ApplicationEventPublisher eventPublisher;

    //---- 이벤트 ----

    @Transactional(readOnly = true)
    public DeletePreviewResponse previewEvent(Long eventId) {
        Event event = findEvent(eventId);
        return DeletePreviewResponse.builder()
                .target("EVENT")
                .id(eventId)
                .name(trim(event.getTitle()))
                .events(1)
                .images(eventImageRepository.countByEventEventId(eventId))
                .participants(participantRepository.countByEventEventId(eventId))
                .inquiries(0)
                .detachedInquiries(inquiryRepository.countByEventEventId(eventId))
                .build();
    }

    //권한 확인은 호출하는 쪽(EventService: 호스트만, AdminService: 관리자)에서 합니다
    @Transactional
    public void deleteEvent(Long eventId) {
        Event event = findEvent(eventId);
        //원본 + 정규화 + 썸네일 (커밋 후 모두 삭제. 폴더 {imageDir}/{eventId} 도 통째로 지웁니다)
        List<String> imageUrls = EventImageRepository.flattenVersionUrls(eventImageRepository.findVersionUrlsByEventId(eventId));

        //1) 문의는 남기고 이벤트 연결만 끊기 (FK 오류 방지)
        inquiryRepository.detachEvent(eventId);
        //2) 이벤트 삭제 → cascade + orphanRemoval 로 이미지 행과 참가자 행도 삭제
        eventRepository.delete(event);
        eventRepository.flush();

        //3) 커밋 후 디스크 파일 삭제
        eventPublisher.publishEvent(new ResourceCleanupEvent(imageUrls, List.of(eventId), List.of(), List.of()));
        log.info("이벤트 삭제: eventId={}, images={}", eventId, imageUrls.size());
    }

    //---- 유저 ----

    @Transactional(readOnly = true)
    public DeletePreviewResponse previewUser(Long userId) {
        Users user = findUser(userId);
        return DeletePreviewResponse.builder()
                .target("USER")
                .id(userId)
                .name(trim(user.getUserName()))
                .events(eventRepository.countByHost(user))
                .images(eventImageRepository.countByHostId(userId))
                .profileImage(user.getProfileImageUrl() != null && !user.getProfileImageUrl().isBlank())
                .participants(participantRepository.countForUserDeletion(userId))
                .inquiries(inquiryRepository.countByUserUserId(userId))
                .detachedInquiries(inquiryRepository.countOthersOnHostedEvents(userId))
                .build();
    }

    //actorEmail: 삭제를 요청한 관리자 (본인 계정 삭제 금지)
    @Transactional
    public void deleteUser(Long userId, String actorEmail) {
        Users user = findUser(userId);
        String email = user.getEmail() == null ? null : user.getEmail().trim();

        if (email != null && email.equalsIgnoreCase(actorEmail == null ? "" : actorEmail.trim())) {
            throw new ConflictException(ErrorCode.CANNOT_DELETE_SELF);
        }
        if (user.getRole() == Role.ADMIN && usersRepository.countByRole(Role.ADMIN) <= 1) {
            throw new ConflictException(ErrorCode.LAST_ADMIN, "마지막 관리자는 삭제할 수 없습니다");
        }

        //커밋 후 지울 파일 목록은 행을 지우기 전에 모읍니다
        List<String> imageUrls = new ArrayList<>(
                EventImageRepository.flattenVersionUrls(eventImageRepository.findVersionUrlsByHostId(userId)));
        if (user.getProfileImageUrl() != null) {
            imageUrls.add(user.getProfileImageUrl());
        }
        List<Long> hostedEventIds = eventRepository.findEventIdsByHostId(userId);

        //FK 순서: 문의 → 참가 → 이미지 → 이벤트 → 유저
        inquiryRepository.detachEventsHostedBy(userId);   //다른 유저의 문의는 남김
        inquiryRepository.deleteAllByUserId(userId);
        participantRepository.deleteAllForUser(userId);
        eventImageRepository.deleteAllByHostId(userId);
        eventRepository.deleteAllByHostId(userId);
        usersRepository.deleteByIdBulk(userId);

        List<String> tokenEmails = email == null ? List.of() : List.of(email);
        eventPublisher.publishEvent(new ResourceCleanupEvent(imageUrls, hostedEventIds, List.of(userId), tokenEmails));
        log.info("유저 삭제: userId={}, events={}, images={}", userId, hostedEventIds.size(), imageUrls.size());
    }

    private Event findEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException("이벤트가 없습니다"));
    }

    private Users findUser(Long userId) {
        return usersRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("유저가 없습니다"));
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
