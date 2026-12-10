package com.social.gatherly.Enum;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

//관리자 이벤트 목록 필터 (이벤트 상태는 저장하지 않고 시작/종료일로 계산합니다)
@Getter
@RequiredArgsConstructor
public enum EventStatusFilter {
    ALL("전체"),
    UPCOMING("시작 전"),
    ONGOING("진행 중"),
    ENDED("종료");

    private final String description;
}
