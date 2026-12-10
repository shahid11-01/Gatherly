package com.social.gatherly.Enum;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

//문의 처리 상태
@Getter
@RequiredArgsConstructor
public enum InquiryStatus {
    OPEN("접수"),
    IN_PROGRESS("처리 중"),
    RESOLVED("해결됨");

    private final String description;
}
