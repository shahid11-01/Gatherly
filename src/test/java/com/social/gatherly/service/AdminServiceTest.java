package com.social.gatherly.service;

import com.social.gatherly.Enum.ParticipantStatus;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.ProviderFilter;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.dto.admin.AdminDashboardResponse;
import com.social.gatherly.dto.admin.AdminUserResponse;
import com.social.gatherly.dto.admin.PageResponse;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.EventParticipantRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.repository.InquiryRepository;
import com.social.gatherly.repository.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock UsersRepository usersRepository;
    @Mock EventRepository eventRepository;
    @Mock EventParticipantRepository participantRepository;
    @Mock InquiryRepository inquiryRepository;
    @Mock DeletionService deletionService;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock PublicUrlResolver publicUrlResolver;

    @InjectMocks AdminService adminService;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(publicUrlResolver.baseUrl()).thenReturn("http://host");
    }

    @Test
    void dashboard_splitsUsersIntoLocalAndSocial() {
        when(usersRepository.countByProvider(Provider.LOCAL)).thenReturn(5L);
        when(usersRepository.countByProvider(Provider.GOOGLE)).thenReturn(3L);
        when(usersRepository.countByProvider(Provider.KAKAO)).thenReturn(2L);
        when(usersRepository.countByCreatedAtAfter(any())).thenReturn(1L);
        when(eventRepository.count()).thenReturn(7L);
        when(eventRepository.countByStartDateAfter(any())).thenReturn(4L);
        when(participantRepository.countByStatus(ParticipantStatus.PENDING)).thenReturn(6L);
        when(participantRepository.countByStatus(ParticipantStatus.APPROVED)).thenReturn(8L);
        when(participantRepository.countByStatus(ParticipantStatus.REJECTED)).thenReturn(9L);

        AdminDashboardResponse d = adminService.getDashboard();

        assertThat(d.getTotalUsers()).isEqualTo(10);
        assertThat(d.getLocalUsers()).isEqualTo(5);
        assertThat(d.getSocialUsers()).isEqualTo(5);
        assertThat(d.getGoogleUsers()).isEqualTo(3);
        assertThat(d.getKakaoUsers()).isEqualTo(2);
        assertThat(d.getTotalEvents()).isEqualTo(7);
        assertThat(d.getUpcomingEvents()).isEqualTo(4);
        assertThat(d.getPendingRequests()).isEqualTo(6);
        assertThat(d.getApprovedRequests()).isEqualTo(8);
        assertThat(d.getRejectedRequests()).isEqualTo(9);
    }

    @Test
    @SuppressWarnings("unchecked")
    void users_socialFilterQueriesGoogleAndKakao_andMapsPage() {
        Users u = new Users();
        u.setUserId(1L);
        u.setUserName("kim   ");               //CHAR 컬럼 뒤 공백
        u.setEmail("kim@test.com  ");
        u.setProvider(Provider.GOOGLE);
        u.setRole(Role.USER);
        u.setProfileImageUrl("/image/p.png");
        u.setCreatedAt(LocalDateTime.now());

        when(usersRepository.searchByProviders(any(), anyString(), any()))
                .thenReturn(new PageImpl<>(List.of(u), PageRequest.of(1, 10), 11));

        PageResponse<AdminUserResponse> res = adminService.getUsers(1, 10, ProviderFilter.SOCIAL, "  kim ");

        ArgumentCaptor<Collection<Provider>> providers = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(usersRepository).searchByProviders(providers.capture(), eq("kim"), pageable.capture());

        assertThat(providers.getValue()).containsExactlyInAnyOrder(Provider.GOOGLE, Provider.KAKAO);
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);

        assertThat(res.getTotal()).isEqualTo(11);
        assertThat(res.getTotalPages()).isEqualTo(2);
        assertThat(res.isLast()).isTrue();
        AdminUserResponse item = res.getContent().get(0);
        assertThat(item.getUserName()).isEqualTo("kim");
        assertThat(item.getEmail()).isEqualTo("kim@test.com");
        assertThat(item.getProfileImageUrl()).isEqualTo("http://host/image/p.png");
    }

    @Test
    @SuppressWarnings("unchecked")
    void users_localFilter_andPageSizeIsClamped() {
        when(usersRepository.searchByProviders(any(), anyString(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        adminService.getUsers(0, 1000, ProviderFilter.LOCAL, null);

        ArgumentCaptor<Collection<Provider>> providers = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(usersRepository).searchByProviders(providers.capture(), eq(""), pageable.capture());
        assertThat(providers.getValue()).containsExactly(Provider.LOCAL);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(50);
    }

    @Test
    void users_negativePageIsRejected() {
        assertThatThrownBy(() -> adminService.getUsers(-1, 10, ProviderFilter.ALL, null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(usersRepository, never()).searchByProviders(any(), any(), any());
    }
}
