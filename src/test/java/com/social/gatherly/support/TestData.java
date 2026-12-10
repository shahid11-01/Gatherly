package com.social.gatherly.support;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.InquiryCategory;
import com.social.gatherly.Enum.InquiryStatus;
import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventImageEntity;
import com.social.gatherly.entity.EventParticipant;
import com.social.gatherly.entity.Inquiry;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.EventImageRepository;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import org.springframework.boot.test.context.TestComponent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

//테스트 데이터 생성/정리 도우미 (H2 전용)
@TestComponent
public class TestData {

    private final UsersRepository usersRepository;
    private final EventRepository eventRepository;
    private final EventImageRepository eventImageRepository;
    private final EventParticipantRepository participantRepository;
    private final InquiryRepository inquiryRepository;

    public TestData(UsersRepository usersRepository, EventRepository eventRepository,
                    EventImageRepository eventImageRepository, EventParticipantRepository participantRepository,
                    InquiryRepository inquiryRepository) {
        this.usersRepository = usersRepository;
        this.eventRepository = eventRepository;
        this.eventImageRepository = eventImageRepository;
        this.participantRepository = participantRepository;
        this.inquiryRepository = inquiryRepository;
    }

    public Users user(String email, Role role) {
        Users user = new Users();
        user.setUserName(email.substring(0, email.indexOf('@')));
        user.setEmail(email);
        user.setPassword("{noop}not-used");
        user.setProvider(Provider.LOCAL);
        user.setRole(role);
        user.setCreatedAt(LocalDateTime.now());
        user.setModifiedAt(LocalDateTime.now());
        return usersRepository.save(user);
    }

    public Event event(Users host, String title) {
        Event event = new Event();
        event.setTitle(title);
        event.setDescription("description");
        event.setStartDate(LocalDateTime.now().plusDays(3));
        event.setEndDate(LocalDateTime.now().plusDays(4));
        event.setMaxParticipants(10);
        event.setCategory(EventCategory.TECH);
        event.setHost(host);
        return eventRepository.save(event);
    }

    public Event saveEvent(Event event) {
        return eventRepository.save(event);
    }

    //이미지 행 + 실제 파일 ({imageDir}/{eventId}/event/{name})
    public Path image(Event event, Path imageDir, String name) {
        String url = "/image/" + event.getEventId() + "/event/" + name;
        eventImageRepository.save(new EventImageEntity(null, event, url));
        return writeFile(imageDir.resolve(String.valueOf(event.getEventId())).resolve("event").resolve(name));
    }

    //프로필 이미지 파일 ({imageDir}/user/{userId}/{name}) + profileImageUrl
    public Path profileImage(Users user, Path imageDir, String name) {
        user.setProfileImageUrl("/image/user/" + user.getUserId() + "/" + name);
        usersRepository.save(user);
        return writeFile(imageDir.resolve("user").resolve(String.valueOf(user.getUserId())).resolve(name));
    }

    public EventParticipant participant(Users user, Event event, ParticipantStatus status) {
        EventParticipant participant = new EventParticipant();
        participant.setUser(user);
        participant.setEvent(event);
        participant.setStatus(status);
        participant.setRequestedAt(LocalDateTime.now());
        return participantRepository.save(participant);
    }

    public Inquiry inquiry(Users user, Event event, InquiryStatus status) {
        Inquiry inquiry = new Inquiry();
        inquiry.setUser(user);
        inquiry.setEvent(event);
        inquiry.setEventTitle(event != null ? event.getTitle() : null);
        inquiry.setCategory(event != null ? InquiryCategory.EVENT : InquiryCategory.OTHER);
        inquiry.setSubject("subject");
        inquiry.setMessage("message");
        inquiry.setStatus(status);
        return inquiryRepository.save(inquiry);
    }

    //FK 순서대로 전부 삭제
    public void clear() {
        inquiryRepository.deleteAllInBatch();
        participantRepository.deleteAllInBatch();
        eventImageRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        usersRepository.deleteAllInBatch();
    }

    private static Path writeFile(Path file) {
        try {
            Files.createDirectories(file.getParent());
            return Files.write(file, new byte[]{1, 2, 3});
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
