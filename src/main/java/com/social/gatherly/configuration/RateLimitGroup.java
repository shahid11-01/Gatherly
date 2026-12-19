package com.social.gatherly.configuration;

import java.util.Map;
import java.util.Optional;

//요청 제한 그룹과 그 그룹에 속한 API (메서드 + 경로).
//경로는 정확히 일치해야 합니다 (컨트롤러의 @RequestMapping 과 같게 유지하세요).
public enum RateLimitGroup {
    LOGIN,
    PASSWORD,
    SIGNUP;

    private static final Map<String, RateLimitGroup> ENDPOINTS = Map.of(
            "POST /api/auth/signin", LOGIN,
            "POST /api/kakao/login", LOGIN,
            "POST /api/google/login", LOGIN,
            "POST /api/auth/changePassword", PASSWORD,
            "POST /api/auth/verify", PASSWORD,
            "POST /api/auth/signup", SIGNUP
    );

    //제한 대상 API 면 그 그룹, 아니면 empty. 끝의 "/" 는 무시합니다 (/api/auth/signin/ 로 우회하지 못하게)
    public static Optional<RateLimitGroup> of(String method, String path) {
        if (method == null || path == null) {
            return Optional.empty();
        }
        String normalized = path.length() > 1 && path.endsWith("/") ? path.replaceAll("/+$", "") : path;
        return Optional.ofNullable(ENDPOINTS.get(method.toUpperCase() + " " + normalized));
    }
}
