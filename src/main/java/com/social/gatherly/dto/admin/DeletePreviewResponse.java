package com.social.gatherly.dto.admin;

import lombok.Builder;
import lombok.Getter;

//삭제 전에 함께 삭제/변경되는 데이터 수 (관리자 확인 창에 표시)
@Getter
@Builder
public class DeletePreviewResponse {
    private String target;            //USER 또는 EVENT
    private Long id;
    private String name;              //유저 이름 또는 이벤트 제목
    private long events;              //삭제되는 이벤트 수
    private long images;              //삭제되는 이벤트 이미지 수 (DB + 파일)
    private boolean profileImage;     //프로필 이미지 파일 삭제 여부
    private long participants;        //삭제되는 참가 기록 수
    private long inquiries;           //삭제되는 문의 수 (유저 본인의 문의)
    private long detachedInquiries;   //남지만 이벤트 연결이 끊기는 문의 수
}
