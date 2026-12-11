package com.social.gatherly.configuration;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * 응답에 넣을 이미지 URL 의 origin(scheme://host:port)을 정합니다.
 * DB 에는 "/image/..." 상대 경로만 저장하고, 응답을 만들 때 이 origin 을 앞에 붙입니다.
 *
 * - global.var.domain (환경 변수 GLOBAL_VAR_DOMAIN 또는 APP_PUBLIC_BASE_URL) 이 실제 공개 호스트면 그 값을 씁니다 (운영).
 * - 비어 있거나 루프백/에뮬레이터 호스트(10.0.2.2, localhost, 127.0.0.1)면 현재 요청의 scheme/host/port 로 만듭니다.
 *   X-Forwarded-Proto / X-Forwarded-Host / X-Forwarded-Port 를 따릅니다 (리버스 프록시 뒤에서 동작).
 * - 요청이 없는 스레드(비동기 작업 등)에서는 설정값을, 그것도 없으면 "" 를 돌려줍니다 (상대 경로 그대로).
 */
@Component
@RequiredArgsConstructor
public class PublicUrlResolver {

    private static final Set<String> LOCAL_HOSTS = Set.of(
            "10.0.2.2", "localhost", "127.0.0.1", "0.0.0.0", "::1", "[::1]"
    );

    private final GlobalConfig globalConfig;

    /** 이미지 URL 앞에 붙일 origin. 끝에 "/" 가 없습니다. 요청도 설정도 없으면 "". */
    public String baseUrl() {
        String configured = normalize(globalConfig.getDomain());
        if (!configured.isEmpty() && !isLocalHost(configured)) {
            return configured;
        }
        HttpServletRequest request = currentRequest();
        if (request != null) {
            return fromRequest(request);
        }
        return configured;
    }

    /** "/image/..." 상대 경로를 절대 URL 로 바꿉니다. null 은 null, 이미 절대 URL 이면 그대로. */
    public String toAbsolute(String path) {
        return join(baseUrl(), path);
    }

    /**
     * origin 과 저장된 경로를 합칩니다. DTO 들이 공통으로 씁니다.
     * null/빈 값은 그대로, 이미 절대 URL(http/https)이면 그대로 돌려줍니다.
     */
    public static String join(String origin, String path) {
        if (path == null || path.isBlank()) {
            return path;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return path;
        }
        String base = origin == null ? "" : origin;
        return base + (path.startsWith("/") ? path : "/" + path);
    }

    static boolean isLocalHost(String url) {
        String host;
        try {
            host = URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (host == null) {
            return false;
        }
        host = host.toLowerCase(Locale.ROOT);
        return LOCAL_HOSTS.contains(host) || host.startsWith("127.");
    }

    static String fromRequest(HttpServletRequest request) {
        String scheme = firstValue(request.getHeader("X-Forwarded-Proto"));
        if (scheme == null) {
            scheme = request.getScheme();
        }
        scheme = scheme.toLowerCase(Locale.ROOT);

        String host = firstValue(request.getHeader("X-Forwarded-Host"));
        String port = null;
        if (host == null) {
            host = request.getServerName();
            port = String.valueOf(request.getServerPort());
        } else if (!hasPort(host)) {
            port = firstValue(request.getHeader("X-Forwarded-Port"));
            //X-Forwarded-Host 에 포트가 없고 X-Forwarded-Port 도 없으면 scheme 의 기본 포트를 씁니다
        }
        if (host.contains(":") && !host.startsWith("[") && host.indexOf(':') != host.lastIndexOf(':')) {
            host = "[" + host + "]"; //IPv6 주소
        }

        StringBuilder sb = new StringBuilder(scheme).append("://").append(host);
        if (port != null && !isDefaultPort(scheme, port)) {
            sb.append(':').append(port);
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty()) {
            sb.append(contextPath);
        }
        return sb.toString();
    }

    private static boolean hasPort(String host) {
        if (host.startsWith("[")) {
            return host.contains("]:");
        }
        int first = host.indexOf(':');
        return first >= 0 && first == host.lastIndexOf(':');
    }

    private static boolean isDefaultPort(String scheme, String port) {
        return ("http".equals(scheme) && "80".equals(port)) || ("https".equals(scheme) && "443".equals(port));
    }

    private static String firstValue(String header) {
        if (header == null) {
            return null;
        }
        String value = header.split(",")[0].trim();
        return value.isEmpty() ? null : value;
    }

    private static String normalize(String domain) {
        if (domain == null) {
            return "";
        }
        String value = domain.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            return servlet.getRequest();
        }
        return null;
    }
}
