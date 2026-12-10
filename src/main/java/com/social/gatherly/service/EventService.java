package com.social.gatherly.service;


import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.configuration.GlobalConfig;
import com.social.gatherly.dto.EventAllResponse;
import com.social.gatherly.dto.EventImageResponse;
import com.social.gatherly.dto.EventRequestDto;
import com.social.gatherly.dto.EventResponseDto;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventImageEntity;
import com.social.gatherly.entity.Users;
import com.social.gatherly.Enum.ImageType;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.EventNotFoundException;
import com.social.gatherly.exception.ForbiddenException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.EventImageRepository;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class EventService {

    private final EventRepository eventRepository;
    private final UsersRepository usersRepository;
    private final ImageService imageService;
    private final EventImageRepository eventImageRepository;
    private final GlobalConfig globalConfig;
    private final EventParticipantRepository participantRepository;
    private final DeletionService deletionService;

    //최신 생성순 (관리자 대시보드의 '최근 이벤트'와 같은 기준). 같은 시각이면 나중에 만든 것이 먼저.
    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("eventId"));


    public Long createEvent(EventRequestDto eventRequestDto, String email) {
        Users host = usersRepository.findByEmail(email).orElseThrow(()
                -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));
        if(eventRequestDto.getEndDate().isBefore(eventRequestDto.getStartDate())) {
            throw new BadRequestException(ErrorCode.END_BEFORE_START);
        }


        Event events = new Event();
        events.setTitle(eventRequestDto.getTitle());
        events.setDescription(eventRequestDto.getDescription());
        events.setStartDate(eventRequestDto.getStartDate());
        events.setEndDate(eventRequestDto.getEndDate());
        events.setMaxParticipants(eventRequestDto.getMaxParticipants());
        events.setCategory(eventRequestDto.getCategory());
        events.setHost(host);
        Event savedEvent = eventRepository.save(events);
        return savedEvent.getEventId();

    }

    @Transactional
    public void updateEvent(EventRequestDto eventRequestDto, String email, Long eventId) {
        Event updatedEvent = eventRepository.findById(eventId)
                        .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));

        if(eventRequestDto.getEndDate().isBefore(eventRequestDto.getStartDate())) {
            throw new BadRequestException(ErrorCode.END_BEFORE_START);
        }


        if(!updatedEvent.getHost().getEmail().equals(email)) {
            throw new ForbiddenException(ErrorCode.NOT_EVENT_HOST);
        }
        updatedEvent.setTitle(eventRequestDto.getTitle());
        updatedEvent.setDescription(eventRequestDto.getDescription());
        updatedEvent.setStartDate(eventRequestDto.getStartDate());
        updatedEvent.setEndDate(eventRequestDto.getEndDate());
        updatedEvent.setCategory(eventRequestDto.getCategory());
        updatedEvent.setMaxParticipants(eventRequestDto.getMaxParticipants());
        eventRepository.save(updatedEvent);

    }

    @Transactional
    public void deleteEvent(Long eventId, String email) {
        Event event = eventRepository.findById(eventId)
                        .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
        //호스트 본인만 삭제할 수 있습니다 (관리자는 /api/admin 경로 사용)
        if(!event.getHost().getEmail().equals(email)) {
            throw new ForbiddenException(ErrorCode.NOT_EVENT_HOST);
        }
        //이미지 행/파일, 참가자, 문의 연결까지 함께 정리
        deletionService.deleteEvent(eventId);
    }

    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> searchEvent(String eventTitle, int page) {
        Page<Event> events = eventRepository.findByTitleContainingIgnoreCase(
                eventTitle, PageRequest.of(page, 10, NEWEST_FIRST));

        return toResponse(events);

    }

    @Transactional
    public List<EventImageResponse> eventImageUpload(Long eventId, List<MultipartFile> images,String email) throws IOException {
        Event events = eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));

        if(!events.getHost().getEmail().equals(email)) {
            throw new ForbiddenException(ErrorCode.NOT_EVENT_HOST);
        }
        if(images.isEmpty()) {
            throw new BadRequestException(ErrorCode.NO_IMAGES);
        }

        //파일 저장 + URL 경로 리스트 받기
        List<String> filePathList = imageService.eventImageUpload(events, images,ImageType.EVENT);

        //DB에 EventImageEntity로 저장
        List<EventImageEntity> entites = filePathList.stream()
                .map(filePath -> new EventImageEntity(null, events, filePath))
                .toList();
        List<EventImageEntity> savedEntities = eventImageRepository.saveAll(entites);

        // 응답 저장
        return savedEntities.stream()
                .map(entity -> EventImageResponse.builder()
                        .id(entity.getEventImageId())
                        .url(globalConfig.getDomain() + entity.getEventImageUrl())
                        .build())
                .toList();
    }


    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getEvents(Integer pageNum, EventCategory category) {
        //pageable 생성: 전체(category == null)와 카테고리 모두 최신 생성순.
        //(이전에는 정렬이 없어 DB 가 돌려주는 순서(대개 오래된 순)로 나왔습니다)
        Pageable page = PageRequest.of(pageNum, 10, NEWEST_FIRST);
        Page<Event> events = (category == null)
                ? eventRepository.findAll(page) //모든 이벤트
                : eventRepository.findByCategory(category, page); //카테고리별로 필터링
        return toResponse(events);
    }


    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getFeatured(int page) {
        try {
            System.out.println("Featured" + page);
            Page<Event> events = eventRepository.findAllOrderByParticipantCountDesc(PageRequest.of(page, 10));
            System.out.println("FEATURED TOTAL = " + events.getTotalElements());
            return toResponse(events);
        }catch (Exception e) {
            e.printStackTrace();
            throw e;
        }

    }

    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getNearby(int page) {
        System.out.println("Nearby" + page);
        Page<Event> events = eventRepository.findByStartDateAfterOrderByStartDateAsc(
                LocalDateTime.now(), PageRequest.of(page, 10));
        System.out.println("Nearby TOTAL = " + events.getTotalElements());
        return toResponse(events);
    }

    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getHosted(String email, int pageNum) {
        System.out.println("Hosted" + pageNum);
        Users host = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));
        Page<Event> events = eventRepository.findByHostOrderByStartDateDesc(host, PageRequest.of(pageNum, 10));
        return toResponse(events);
    }

    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getJoined(String email, int pageNum) {
        System.out.println("Joined events" + pageNum);
        Page<Event>events = eventRepository.findJoinedByEmail(
                email, ParticipantStatus.APPROVED, PageRequest.of(pageNum,10));
        System.out.println("joined total" +events.getTotalElements());
        return  toResponse(events);
    }

    @Transactional(readOnly = true)
    public EventAllResponse<EventResponseDto> getPending(String email, int pageNum) {
        Page<Event>events = eventRepository.findJoinedByEmail(
                email, ParticipantStatus.PENDING, PageRequest.of(pageNum,10));
        System.out.println("pending total" +events.getTotalElements());
                return toResponse(events);
    }



    private EventAllResponse<EventResponseDto> toResponse(Page<Event> events) {
        //DTO 변환-> page 안의 실제 event 목록 꺼내기(하나씩 꺼냄)
        List<EventResponseDto> eventResponseDtoList = events.getContent()
                .stream()
                .map(e -> EventResponseDto.from(e, globalConfig.getDomain()))
                .toList();

        return EventAllResponse.<EventResponseDto>builder()
                .events(eventResponseDtoList)
                .page(events.getNumber())
                .size(events.getSize())
                .total(events.getTotalElements())
                .totalPages(events.getTotalPages())
                .last(events.isLast())
                .build();
    }

    @Transactional(readOnly = true)
    public EventResponseDto getEvent(Long eventId, String email) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(()-> new EventNotFoundException(ErrorCode.EVENT_NOT_FOUND));
        EventResponseDto dto = EventResponseDto.from(event, globalConfig.getDomain());
        participantRepository.findByEventAndUserEmail(event, email)
                .ifPresent(p -> dto.setMyStatus(p.getStatus().name()));

        return dto;
    }


}
