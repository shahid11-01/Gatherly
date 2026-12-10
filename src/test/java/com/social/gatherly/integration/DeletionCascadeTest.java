package com.social.gatherly.integration;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.dto.admin.AdminEventUpdateRequest;
import com.social.gatherly.dto.admin.AdminUserUpdateRequest;
import com.social.gatherly.dto.admin.DeletePreviewResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.ConflictException;
import com.social.gatherly.exception.ForbiddenException;
import com.social.gatherly.repository.EventImageRepository;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import com.social.gatherly.service.AdminService;
import com.social.gatherly.service.DeletionService;
import com.social.gatherly.service.EventService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

//삭제 cascade 통합 테스트: 테스트 메서드에 트랜잭션이 없으므로 서비스 트랜잭션이 실제로 커밋되고,
//커밋 후(AFTER_COMMIT) 파일 삭제까지 확인할 수 있습니다.
class DeletionCascadeTest extends H2IntegrationTest {

    @Autowired TestData data;
    @Autowired DeletionService deletionService;
    @Autowired EventService eventService;
    @Autowired AdminService adminService;

    @Autowired UsersRepository usersRepository;
    @Autowired EventRepository eventRepository;
    @Autowired EventImageRepository imageRepository;
    @Autowired EventParticipantRepository participantRepository;
    @Autowired InquiryRepository inquiryRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    @Test
    void deleteEvent_removesImageRowsFilesAndParticipants_andKeepsInquiryWithTitle() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Event event = data.event(host, "Party");
        Path img1 = data.image(event, IMAGE_DIR, "a.png");
        Path img2 = data.image(event, IMAGE_DIR, "b.png");
        data.participant(guest, event, ParticipantStatus.APPROVED);
        Inquiry inquiry = data.inquiry(guest, event, InquiryStatus.OPEN);

        DeletePreviewResponse preview = deletionService.previewEvent(event.getEventId());
        assertThat(preview.getImages()).isEqualTo(2);
        assertThat(preview.getParticipants()).isEqualTo(1);
        assertThat(preview.getDetachedInquiries()).isEqualTo(1);

        deletionService.deleteEvent(event.getEventId());

        assertThat(eventRepository.findById(event.getEventId())).isEmpty();
        assertThat(imageRepository.count()).isZero();
        assertThat(participantRepository.count()).isZero();
        assertThat(Files.exists(img1)).isFalse();
        assertThat(Files.exists(img2)).isFalse();
        assertThat(Files.exists(IMAGE_DIR.resolve(String.valueOf(event.getEventId())))).isFalse();

        //문의는 남고, 이벤트 연결만 끊기며 제목은 보관됩니다
        Inquiry kept = inquiryRepository.findWithUserByInquiryId(inquiry.getInquiryId()).orElseThrow();
        assertThat(kept.getEvent()).isNull();
        assertThat(kept.getEventTitle()).isEqualTo("Party");
        //유저는 그대로
        assertThat(usersRepository.count()).isEqualTo(2);
    }

    @Test
    void deleteEvent_missingFileOnDisk_doesNotBreakDelete() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");
        Path img = data.image(event, IMAGE_DIR, "gone.png");
        Files.delete(img);   //파일이 이미 없어도

        deletionService.deleteEvent(event.getEventId());

        assertThat(eventRepository.count()).isZero();
        assertThat(imageRepository.count()).isZero();
    }

    @Test
    void hostDeletesOwnEvent_viaEventService_cleansFiles_butOtherUserIsForbidden() {
        Users host = data.user("host@test.com", Role.USER);
        Users other = data.user("other@test.com", Role.USER);
        Event event = data.event(host, "Party");
        Path img = data.image(event, IMAGE_DIR, "a.png");

        assertThatThrownBy(() -> eventService.deleteEvent(event.getEventId(), "other@test.com"))
                .isInstanceOf(ForbiddenException.class);
        assertThat(eventRepository.count()).isEqualTo(1);
        assertThat(Files.exists(img)).isTrue();

        eventService.deleteEvent(event.getEventId(), "host@test.com");
        assertThat(eventRepository.count()).isZero();
        assertThat(imageRepository.count()).isZero();
        assertThat(Files.exists(img)).isFalse();
        assertThat(usersRepository.findById(other.getUserId())).isPresent();
    }

    @Test
    void deleteUser_removesHostedEventsImagesParticipationsInquiriesProfileImageAndToken() {
        Users victim = data.user("victim@test.com", Role.USER);
        Users other = data.user("other@test.com", Role.USER);
        Users admin = data.user("admin@test.com", Role.ADMIN);

        //victim 이 호스트한 이벤트 (이미지 2, 다른 유저 참가 1, 다른 유저 문의 1)
        Event hosted = data.event(victim, "Victim event");
        Path hostedImg1 = data.image(hosted, IMAGE_DIR, "h1.png");
        Path hostedImg2 = data.image(hosted, IMAGE_DIR, "h2.png");
        data.participant(other, hosted, ParticipantStatus.PENDING);
        Inquiry othersInquiry = data.inquiry(other, hosted, InquiryStatus.OPEN);

        //다른 유저의 이벤트에 victim 이 참가 + victim 의 문의
        Event othersEvent = data.event(other, "Other event");
        Path othersImg = data.image(othersEvent, IMAGE_DIR, "o1.png");
        data.participant(victim, othersEvent, ParticipantStatus.APPROVED);
        data.inquiry(victim, othersEvent, InquiryStatus.RESOLVED);
        data.inquiry(victim, null, InquiryStatus.OPEN);

        Path profile = data.profileImage(victim, IMAGE_DIR, "me.png");
        Path oldProfile = profile.resolveSibling("old.png");
        data.profileImage(victim, IMAGE_DIR, "old.png");
        data.profileImage(victim, IMAGE_DIR, "me.png");

        DeletePreviewResponse preview = deletionService.previewUser(victim.getUserId());
        assertThat(preview.getEvents()).isEqualTo(1);
        assertThat(preview.getImages()).isEqualTo(2);
        assertThat(preview.isProfileImage()).isTrue();
        assertThat(preview.getParticipants()).isEqualTo(2);
        assertThat(preview.getInquiries()).isEqualTo(2);
        assertThat(preview.getDetachedInquiries()).isEqualTo(1);

        adminService.deleteUser(victim.getUserId(), admin.getEmail());

        assertThat(usersRepository.findById(victim.getUserId())).isEmpty();
        assertThat(eventRepository.findById(hosted.getEventId())).isEmpty();
        assertThat(imageRepository.findEventImageUrlsByEventId(hosted.getEventId())).isEmpty();
        assertThat(participantRepository.count()).isZero();
        assertThat(inquiryRepository.countByUserUserId(victim.getUserId())).isZero();
        assertThat(Files.exists(hostedImg1)).isFalse();
        assertThat(Files.exists(hostedImg2)).isFalse();
        assertThat(Files.exists(profile)).isFalse();
        assertThat(Files.exists(oldProfile)).isFalse();
        assertThat(Files.exists(IMAGE_DIR.resolve("user").resolve(String.valueOf(victim.getUserId())))).isFalse();
        verify(refreshTokenService).deleteRefreshToken("victim@test.com");

        //다른 유저의 데이터는 그대로 (이벤트, 이미지 파일, 문의는 연결만 끊김)
        assertThat(eventRepository.findById(othersEvent.getEventId())).isPresent();
        assertThat(Files.exists(othersImg)).isTrue();
        Inquiry kept = inquiryRepository.findWithUserByInquiryId(othersInquiry.getInquiryId()).orElseThrow();
        assertThat(kept.getEvent()).isNull();
        assertThat(kept.getEventTitle()).isEqualTo("Victim event");
        assertThat(usersRepository.count()).isEqualTo(2);
    }

    @Test
    void deleteUser_whoOnlyParticipates_removesOnlyTheirParticipation_andKeepsOthersEvents() {
        Users host = data.user("host@test.com", Role.USER);
        Users guest = data.user("guest@test.com", Role.USER);
        Users stays = data.user("stays@test.com", Role.USER);
        Users admin = data.user("admin@test.com", Role.ADMIN);

        Event party = data.event(host, "Party");
        Path partyImg = data.image(party, IMAGE_DIR, "p.png");
        Event meetup = data.event(host, "Meetup");
        data.participant(guest, party, ParticipantStatus.APPROVED);
        data.participant(guest, meetup, ParticipantStatus.PENDING);
        data.participant(stays, party, ParticipantStatus.APPROVED);

        DeletePreviewResponse preview = deletionService.previewUser(guest.getUserId());
        assertThat(preview.getEvents()).isZero();
        assertThat(preview.getImages()).isZero();
        assertThat(preview.getParticipants()).isEqualTo(2);

        adminService.deleteUser(guest.getUserId(), admin.getEmail());

        assertThat(usersRepository.findById(guest.getUserId())).isEmpty();
        assertThat(participantRepository.countByUserUserId(guest.getUserId())).isZero();
        //호스트의 이벤트, 이미지, 다른 참가자는 그대로
        assertThat(eventRepository.findById(party.getEventId())).isPresent();
        assertThat(eventRepository.findById(meetup.getEventId())).isPresent();
        assertThat(imageRepository.countByEventEventId(party.getEventId())).isEqualTo(1);
        assertThat(Files.exists(partyImg)).isTrue();
        assertThat(participantRepository.countByEventEventId(party.getEventId())).isEqualTo(1);
        assertThat(participantRepository.findByUserUserIdAndEventEventId(stays.getUserId(), party.getEventId())).isPresent();
        assertThat(usersRepository.findById(host.getUserId())).isPresent();
    }

    @Test
    void deleteUser_missingFilesOnDisk_doesNotBreakDelete() throws Exception {
        Users victim = data.user("victim@test.com", Role.USER);
        Users admin = data.user("admin@test.com", Role.ADMIN);
        Event hosted = data.event(victim, "Victim event");
        Path img = data.image(hosted, IMAGE_DIR, "gone.png");
        Path profile = data.profileImage(victim, IMAGE_DIR, "gone.png");
        //파일과 폴더가 이미 없어도
        Files.delete(img);
        Files.delete(profile);
        Files.delete(profile.getParent());

        adminService.deleteUser(victim.getUserId(), admin.getEmail());

        assertThat(usersRepository.findById(victim.getUserId())).isEmpty();
        assertThat(eventRepository.findById(hosted.getEventId())).isEmpty();
        assertThat(imageRepository.findEventImageUrlsByEventId(hosted.getEventId())).isEmpty();
        assertThat(Files.exists(IMAGE_DIR.resolve(String.valueOf(hosted.getEventId())))).isFalse();
    }

    @Test
    void adminCannotDeleteOwnAccount_andNothingIsRemoved() {
        Users admin = data.user("admin@test.com", Role.ADMIN);
        data.user("admin2@test.com", Role.ADMIN);
        Path profile = data.profileImage(admin, IMAGE_DIR, "me.png");

        assertThatThrownBy(() -> adminService.deleteUser(admin.getUserId(), "admin@test.com"))
                .isInstanceOf(ConflictException.class);

        assertThat(usersRepository.findById(admin.getUserId())).isPresent();
        assertThat(Files.exists(profile)).isTrue();
        verify(refreshTokenService, never()).deleteRefreshToken(anyString());
    }

    @Test
    void lastAdminCannotBeDeletedOrDemoted() {
        Users onlyAdmin = data.user("admin@test.com", Role.ADMIN);

        assertThatThrownBy(() -> deletionService.deleteUser(onlyAdmin.getUserId(), "someone@test.com"))
                .isInstanceOf(ConflictException.class);

        AdminUserUpdateRequest demote = new AdminUserUpdateRequest();
        demote.setUserName("Admin");
        demote.setEmail("admin@test.com");
        demote.setRole(Role.USER);
        assertThatThrownBy(() -> adminService.updateUser(onlyAdmin.getUserId(), demote, "someone@test.com"))
                .isInstanceOf(ConflictException.class);

        assertThat(usersRepository.findById(onlyAdmin.getUserId()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void secondAdminCanBeDemotedByAnotherAdmin_butNotBySelf() {
        Users a = data.user("a@test.com", Role.ADMIN);
        Users b = data.user("b@test.com", Role.ADMIN);

        AdminUserUpdateRequest demoteB = new AdminUserUpdateRequest();
        demoteB.setUserName("b");
        demoteB.setEmail("b@test.com");
        demoteB.setRole(Role.USER);

        assertThatThrownBy(() -> adminService.updateUser(b.getUserId(), demoteB, "b@test.com"))
                .isInstanceOf(ConflictException.class);

        adminService.updateUser(b.getUserId(), demoteB, a.getEmail());
        assertThat(usersRepository.findById(b.getUserId()).orElseThrow().getRole()).isEqualTo(Role.USER);
    }

    @Test
    void adminEventUpdate_rejectsCapacityBelowApprovedCount() {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");
        data.participant(data.user("g1@test.com", Role.USER), event, ParticipantStatus.APPROVED);
        data.participant(data.user("g2@test.com", Role.USER), event, ParticipantStatus.APPROVED);

        AdminEventUpdateRequest request = new AdminEventUpdateRequest();
        request.setTitle("New title");
        request.setDescription("New description");
        request.setCategory(EventCategory.MUSIC);
        request.setStartDate(LocalDateTime.now().plusDays(1));
        request.setEndDate(LocalDateTime.now().plusDays(2));
        request.setMaxParticipants(1);

        assertThatThrownBy(() -> adminService.updateEvent(event.getEventId(), request))
                .isInstanceOf(ConflictException.class);

        request.setMaxParticipants(2);
        assertThat(adminService.updateEvent(event.getEventId(), request).getTitle()).isEqualTo("New title");
        assertThat(eventRepository.findById(event.getEventId()).orElseThrow().getCategory()).isEqualTo(EventCategory.MUSIC);
    }
}
