package com.social.gatherly.dto.admin;

import com.social.gatherly.Enum.EventCategory;

//카테고리별 이벤트 수
public record CategoryCount(EventCategory category, long count) {
}
