package com.social.gatherly.integration;

import com.social.gatherly.Enum.EventCategory;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.dto.EventResponseDto;
import com.social.gatherly.dto.UpdateUserRequest;
import com.social.gatherly.dto.UpdateUserResponse;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.UsersRepository;
import com.social.gatherly.service.EventService;
import com.social.gatherly.service.UserService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class EventListAndProfileTest extends H2IntegrationTest {

    @Autowired TestData data;
    @Autowired EventService eventService;
    @Autowired UserService userService;
    @Autowired EventRepository eventRepository;
    @Autowired UsersRepository usersRepository;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    private Event event(Users host, String title, EventCategory category, LocalDateTime start) {
        Event event = data.event(host, title);
        event.setCategory(category);
        event.setStartDate(start);
        event.setEndDate(start.plusHours(2));
        return eventRepository.save(event);
    }

    //2번: "전체"(category 없음)는 필터 없이 최신 생성순이며, 이미 시작한 이벤트도 포함합니다
    @Test
    void allEvents_areNewestFirst_andIncludeStartedEvents() {
        Users host = data.user("host@test.com", Role.USER);
        event(host, "old-past", EventCategory.OUTDOOR, LocalDateTime.now().minusDays(2));
        event(host, "middle-future", EventCategory.TECH, LocalDateTime.now().plusDays(2));
        event(host, "new-past", EventCategory.OUTDOOR, LocalDateTime.now().minusHours(1));

        List<String> all = eventService.getEvents(0, null).getEvents().stream()
                .map(EventResponseDto::getTitle).toList();
        assertThat(all).containsExactly("new-past", "middle-future", "old-past");

        List<String> outdoor = eventService.getEvents(0, EventCategory.OUTDOOR).getEvents().stream()
                .map(EventResponseDto::getTitle).toList();
        assertThat(outdoor).containsExactly("new-past", "old-past");

        //카테고리 -> 전체로 돌아와도 같은 결과
        assertThat(eventService.getEvents(0, null).getEvents()).hasSize(3);
    }

    //3번: 소셜 계정도 이름/전화번호를 수정할 수 있습니다 (이메일은 그대로)
    @Test
    void socialUser_canUpdateNameAndPhone_butNotEmail() {
        Users social = data.user("social@test.com", Role.USER);
        social.setProvider(Provider.GOOGLE);
        usersRepository.save(social);

        UpdateUserRequest request = new UpdateUserRequest();
        request.setUserName("New Name");
        request.setUserPhone("010-1111-2222");
        request.setEmail("social@test.com");
        UpdateUserResponse response = userService.updateUser(request, "social@test.com");

        assertThat(response.getUser().getUserName()).isEqualTo("New Name");
        assertThat(response.getUser().getUserPhone()).isEqualTo("010-1111-2222");
        assertThat(response.getAccessToken()).isNull();
        Users saved = usersRepository.findByEmail("social@test.com").orElseThrow();
        assertThat(saved.getUserName()).isEqualTo("New Name");
        assertThat(saved.getUserPhone()).isEqualTo("010-1111-2222");

        request.setEmail("other@test.com");
        assertThatThrownBy(() -> userService.updateUser(request, "social@test.com"))
                .isInstanceOf(BadRequestException.class)
                .satisfies(e -> assertThat(((BadRequestException) e).getErrorCode()).isEqualTo(ErrorCode.SOCIAL_EMAIL_IMMUTABLE));
        assertThat(usersRepository.findByEmail("social@test.com")).isPresent();
    }

    //로컬 계정이 이메일을 바꾸면 새 토큰을 받고, 이전 refresh token 은 지워집니다
    @Test
    void localUser_emailChange_returnsNewTokens() {
        data.user("local@test.com", Role.USER);

        UpdateUserRequest request = new UpdateUserRequest();
        request.setUserName("Local");
        request.setUserPhone("");
        request.setEmail("changed@test.com");
        UpdateUserResponse response = userService.updateUser(request, "local@test.com");

        assertThat(response.getUser().getEmail()).isEqualTo("changed@test.com");
        assertThat(response.getUser().getUserPhone()).isNull();
        assertThat(response.getAccessToken()).isNotBlank();
        assertThat(response.getRefreshToken()).isNotBlank();
        verify(refreshTokenService).deleteRefreshToken("local@test.com");
        verify(refreshTokenService).saveFreshToken(eq("changed@test.com"), anyString());
        assertThat(usersRepository.findByEmail("local@test.com")).isEmpty();
    }

    @Test
    void localUser_nameOnlyChange_keepsTokens() {
        data.user("same@test.com", Role.USER);
        UpdateUserRequest request = new UpdateUserRequest();
        request.setUserName("Renamed");
        request.setEmail("same@test.com");

        UpdateUserResponse response = userService.updateUser(request, "same@test.com");

        assertThat(response.getUser().getUserName()).isEqualTo("Renamed");
        assertThat(response.getAccessToken()).isNull();
        verify(refreshTokenService, never()).deleteRefreshToken(anyString());
    }
}
