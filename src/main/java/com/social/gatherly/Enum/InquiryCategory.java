package com.social.gatherly.Enum;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

//문의 종류
@Getter
@RequiredArgsConstructor
public enum InquiryCategory {
    EVENT("이벤트"),
    ACCOUNT("계정"),
    BUG("오류"),
    OTHER("기타");

    private final String description;
}
