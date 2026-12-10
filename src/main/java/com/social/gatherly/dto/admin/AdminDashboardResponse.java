package com.social.gatherly.dto.admin;

import lombok.Builder;
import lombok.Getter;
import com.social.gatherly.dto.inquiry.InquiryResponse;

import java.util.List;

//관리자 대시보드 통계 응답
@Getter
@Builder
public class AdminDashboardResponse {
    //유저 통계
    private long totalUsers;      //전체 유저 수
    private long localUsers;      //LOCAL(이메일 가입) 유저 수
    private long socialUsers;     //SOCIAL(GOOGLE + KAKAO) 유저 수
    private long googleUsers;     //GOOGLE 유저 수
    private long kakaoUsers;      //KAKAO 유저 수
    private long newUsersToday;   //오늘 가입한 유저 수
    private long newUsersThisWeek;//최근 7일 가입한 유저 수

    //이벤트 통계
    private long totalEvents;     //전체 이벤트 수
    private long upcomingEvents;  //시작 전 이벤트 수

    //참가 요청 통계
    private long pendingRequests;  //대기 중
    private long approvedRequests; //승인됨
    private long rejectedRequests; //거절됨

    //기간별 통계
    private long newUsers30Days;   //최근 30일 가입한 유저 수
    private long newEvents7Days;   //최근 7일 생성된 이벤트 수
    private long newEvents30Days;  //최근 30일 생성된 이벤트 수

    //문의 통계
    private long openInquiries;        //접수
    private long inProgressInquiries;  //처리 중
    private long resolvedInquiries;    //해결됨

    //카테고리별 이벤트 수 (모든 카테고리, 0 포함)
    private List<CategoryCount> eventsPerCategory;

    //최근 활동
    private List<AdminUserResponse> latestUsers;
    private List<AdminEventResponse> latestEvents;
    private List<InquiryResponse> latestInquiries;
}
