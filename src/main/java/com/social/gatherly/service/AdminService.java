package com.social.gatherly.service;

import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.EventStatusFilter;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.ProviderFilter;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.dto.admin.AdminDashboardResponse;
import com.social.gatherly.dto.admin.AdminEventResponse;
import com.social.gatherly.dto.admin.AdminEventUpdateRequest;
import com.social.gatherly.dto.admin.AdminUserDetailResponse;
import com.social.gatherly.dto.admin.AdminUserResponse;
import com.social.gatherly.dto.admin.AdminUserUpdateRequest;
import com.social.gatherly.dto.admin.CategoryCount;
import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.dto.inquiry.InquiryResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.event.ResourceCleanupEvent;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.DuplicateEmailException;
import com.social.gatherly.exception.EventNotFoundException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.AdminSpecifications;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminService {

    private static final int MAX_PAGE_SIZE = 50;

    private final UsersRepository usersRepository;
    private final EventRepository eventRepository;
    private final EventParticipantRepository participantRepository;
    private final InquiryRepository inquiryRepository;
    private final DeletionService deletionService;
    private final ApplicationEventPublisher eventPublisher;
    private final PublicUrlResolver publicUrlResolver;
    private final AuthUserCache authUserCache;

    private static int pageSize(int page, int size) {
        if (page < 0) {
            throw new BadRequestException(ErrorCode.INVALID_PAGE);
        }
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }

    //관리자 대시보드 통계
    @Transactional(readOnly = true)
    public AdminDashboardResponse getDashboard() {
        long local = usersRepository.countByProvider(Provider.LOCAL);
        long google = usersRepository.countByProvider(Provider.GOOGLE);
        long kakao = usersRepository.countByProvider(Provider.KAKAO);
        LocalDateTime now = LocalDateTime.now();
        String domain = publicUrlResolver.baseUrl();

        //모든 카테고리를 0 부터 채운 뒤 DB 집계를 더합니다 (차트에 빈 카테고리도 표시)
        Map<EventCategory, Long> perCategory = new EnumMap<>(EventCategory.class);
        Arrays.stream(EventCategory.values()).forEach(c -> perCategory.put(c, 0L));
        for (Object[] row : eventRepository.countGroupByCategory()) {
            if (row[0] instanceof EventCategory category && row[1] instanceof Number count) {
                perCategory.put(category, count.longValue());
            }
        }
        List<CategoryCount> eventsPerCategory = perCategory.entrySet().stream()
                .map(e -> new CategoryCount(e.getKey(), e.getValue()))
                .toList();

        return AdminDashboardResponse.builder()
                .totalUsers(local + google + kakao)
                .localUsers(local)
                .socialUsers(google + kakao)
                .googleUsers(google)
                .kakaoUsers(kakao)
                .newUsersToday(usersRepository.countByCreatedAtAfter(LocalDate.now().atStartOfDay()))
                .newUsersThisWeek(usersRepository.countByCreatedAtAfter(now.minusDays(7)))
                .newUsers30Days(usersRepository.countByCreatedAtAfter(now.minusDays(30)))
                .totalEvents(eventRepository.count())
                .upcomingEvents(eventRepository.countByStartDateAfter(now))
                .newEvents7Days(eventRepository.countByCreatedAtAfter(now.minusDays(7)))
                .newEvents30Days(eventRepository.countByCreatedAtAfter(now.minusDays(30)))
                .pendingRequests(participantRepository.countByStatus(ParticipantStatus.PENDING))
                .approvedRequests(participantRepository.countByStatus(ParticipantStatus.APPROVED))
                .rejectedRequests(participantRepository.countByStatus(ParticipantStatus.REJECTED))
                .openInquiries(inquiryRepository.countByStatus(InquiryStatus.OPEN))
                .inProgressInquiries(inquiryRepository.countByStatus(InquiryStatus.IN_PROGRESS))
                .resolvedInquiries(inquiryRepository.countByStatus(InquiryStatus.RESOLVED))
                .eventsPerCategory(eventsPerCategory)
                .latestUsers(usersRepository.findTop5ByOrderByCreatedAtDescUserIdDesc().stream()
                        .map(u -> AdminUserResponse.from(u, domain)).toList())
                .latestEvents(toEventResponses(eventRepository.findTop5ByOrderByCreatedAtDescEventIdDesc(), now))
                .latestInquiries(inquiryRepository.findTop5ByOrderByCreatedAtDesc().stream()
                        .map(i -> InquiryResponse.from(i, domain)).toList())
                .build();
    }

    //---- 유저 ----

    //유저 목록 (provider 필터 + 검색 + 페이지네이션, 최신 가입순)
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> getUsers(int page, int size, ProviderFilter filter, String keyword) {
        int pageSize = pageSize(page, size);
        ProviderFilter providerFilter = (filter == null) ? ProviderFilter.ALL : filter;
        String search = (keyword == null) ? "" : keyword.trim();

        Page<Users> users = usersRepository.searchByProviders(
                providerFilter.getProviders(),
                search,
                PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "createdAt", "userId"))
        );
        String domain = publicUrlResolver.baseUrl();
        return PageResponse.of(users, u -> AdminUserResponse.from(u, domain));
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUser(Long userId) {
        return toDetail(findUser(userId));
    }

    //이름/이메일/전화번호/권한 수정
    //- 본인의 이메일과 권한은 바꿀 수 없습니다 (로그인이 끊기거나 관리자 권한을 잃는 것 방지)
    //- 마지막 관리자는 USER 로 바꿀 수 없습니다
    //- 소셜 계정의 이메일은 바꿀 수 없습니다 (소셜 로그인이 이메일로 계정을 찾음)
    @Transactional
    public AdminUserDetailResponse updateUser(Long userId, AdminUserUpdateRequest request, String actorEmail) {
        Users user = findUser(userId);
        String currentEmail = user.getEmail() == null ? "" : user.getEmail().trim();
        String newEmail = request.getEmail().trim();
        boolean self = currentEmail.equalsIgnoreCase(actorEmail == null ? "" : actorEmail.trim());
        boolean emailChanged = !currentEmail.equals(newEmail);

        if (request.getRole() != user.getRole()) {
            if (self) {
                throw new ConflictException(ErrorCode.CANNOT_CHANGE_OWN_ROLE);
            }
            if (user.getRole() == Role.ADMIN && usersRepository.countByRole(Role.ADMIN) <= 1) {
                throw new ConflictException(ErrorCode.LAST_ADMIN, "마지막 관리자의 권한은 변경할 수 없습니다");
            }
        }
        if (emailChanged) {
            if (self) {
                throw new ConflictException(ErrorCode.CANNOT_CHANGE_OWN_EMAIL);
            }
            if (user.getProvider() != Provider.LOCAL) {
                throw new BadRequestException(ErrorCode.SOCIAL_EMAIL_IMMUTABLE);
            }
            if (usersRepository.existsByEmailIgnoreCaseAndUserIdNot(newEmail, userId)) {
                throw new DuplicateEmailException(ErrorCode.EMAIL_ALREADY_EXISTS);
            }
        }

        //권한이 바뀌면 JWT 필터 캐시를 커밋 후 바로 비워 새 권한이 즉시 적용되게 합니다
        if (request.getRole() != user.getRole()) {
            authUserCache.evictAfterCommit(currentEmail);
        }

        user.setUserName(request.getUserName().trim());
        String phone = request.getUserPhone() == null ? null : request.getUserPhone().trim();
        user.setUserPhone(phone == null || phone.isEmpty() ? null : phone);
        user.setRole(request.getRole());
        if (emailChanged) {
            user.setEmail(newEmail);
        }
        user.setModifiedAt(LocalDateTime.now());
        usersRepository.saveAndFlush(user);

        //이메일이 바뀌면 이전 이메일의 refresh token 을 커밋 후 삭제 (다시 로그인 필요)
        if (emailChanged) {
            eventPublisher.publishEvent(ResourceCleanupEvent.refreshTokensOnly(currentEmail));
        }
        return toDetail(user);
    }

    public void deleteUser(Long userId, String actorEmail) {
        deletionService.deleteUser(userId, actorEmail);
    }

    private AdminUserDetailResponse toDetail(Users user) {
        Long id = user.getUserId();
        return AdminUserDetailResponse.from(
                user,
                publicUrlResolver.baseUrl(),
                eventRepository.countByHost(user),
                participantRepository.countByUserUserId(id),
                inquiryRepository.countByUserUserId(id)
        );
    }

    private Users findUser(Long userId) {
        return usersRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("유저가 없습니다"));
    }

    //---- 이벤트 ----

    @Transactional(readOnly = true)
    public PageResponse<AdminEventResponse> getEvents(int page, int size, String keyword,
                                                      EventCategory category, EventStatusFilter status) {
        int pageSize = pageSize(page, size);
        LocalDateTime now = LocalDateTime.now();
        Page<Event> events = eventRepository.findAll(
                AdminSpecifications.events(keyword, category, status, now),
                PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "createdAt", "eventId"))
        );
        List<AdminEventResponse> content = toEventResponses(events.getContent(), now);
        return PageResponse.of(events, content);
    }

    //상태별 참가 수는 GROUP BY 한 번, 호스트/이미지는 @BatchSize IN 쿼리로 읽습니다 (이벤트마다 참가자 전체를 읽던 N+1 제거)
    private List<AdminEventResponse> toEventResponses(List<Event> events, LocalDateTime now) {
        String domain = publicUrlResolver.baseUrl();
        ParticipantCounts counts = ParticipantCounts.forEvents(participantRepository, events);
        return events.stream()
                .map(e -> toEventResponse(e, domain, now, counts))
                .toList();
    }

    private static AdminEventResponse toEventResponse(Event e, String domain, LocalDateTime now, ParticipantCounts counts) {
        return AdminEventResponse.from(e, domain, now,
                counts.of(e.getEventId(), ParticipantStatus.APPROVED),
                counts.of(e.getEventId(), ParticipantStatus.PENDING),
                counts.of(e.getEventId(), ParticipantStatus.REJECTED));
    }

    @Transactional(readOnly = true)
    public AdminEventResponse getEvent(Long eventId) {
        return toEventResponses(List.of(findEvent(eventId)), LocalDateTime.now()).get(0);
    }

    //이벤트 행을 잠근 뒤(참가 승인과 같은 락) 승인 수를 세므로 동시에 승인이 일어나도 정원이 승인 수보다 작아지지 않습니다
    @Transactional
    public AdminEventResponse updateEvent(Long eventId, AdminEventUpdateRequest request) {
        Event event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new EventNotFoundException("이벤트가 없습니다"));
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BadRequestException(ErrorCode.END_BEFORE_START);
        }
        long approved = participantRepository.countByEventEventIdAndStatus(eventId, ParticipantStatus.APPROVED);
        if (request.getMaxParticipants() < approved) {
            throw new ConflictException(ErrorCode.CAPACITY_BELOW_APPROVED, "최대 참가자 수는 승인된 참가자 수(" + approved + ")보다 작을 수 없습니다");
        }
        event.setTitle(request.getTitle().trim());
        event.setDescription(request.getDescription().trim());
        event.setCategory(request.getCategory());
        event.setStartDate(request.getStartDate());
        event.setEndDate(request.getEndDate());
        event.setMaxParticipants(request.getMaxParticipants());
        eventRepository.saveAndFlush(event);
        return toEventResponses(List.of(event), LocalDateTime.now()).get(0);
    }

    public void deleteEvent(Long eventId) {
        deletionService.deleteEvent(eventId);
    }

    private Event findEvent(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException("이벤트가 없습니다"));
    }
}
