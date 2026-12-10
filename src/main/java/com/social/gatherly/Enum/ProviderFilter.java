package com.social.gatherly.Enum;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;

//관리자 유저 목록 필터 (SOCIAL = GOOGLE + KAKAO)
@Getter
@RequiredArgsConstructor
public enum ProviderFilter {
    ALL(List.of(Provider.LOCAL, Provider.GOOGLE, Provider.KAKAO)),
    LOCAL(List.of(Provider.LOCAL)),
    SOCIAL(List.of(Provider.GOOGLE, Provider.KAKAO)),
    GOOGLE(List.of(Provider.GOOGLE)),
    KAKAO(List.of(Provider.KAKAO));

    private final List<Provider> providers;
}
