package com.social.gatherly.configuration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;

//이미지 URL origin: 설정값(운영) vs 요청 호스트(개발/루프백)
class PublicUrlResolverTest {

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static PublicUrlResolver resolver(String domain) {
        GlobalConfig config = new GlobalConfig();
        config.setDomain(domain);
        return new PublicUrlResolver(config);
    }

    private static MockHttpServletRequest request(String scheme, String host, int port) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/event/44");
        request.setScheme(scheme);
        request.setServerName(host);
        request.setServerPort(port);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @Test
    void defaultDomainIsBlank() {
        assertThat(new GlobalConfig().getDomain()).isEmpty();
    }

    @Test
    void blankDomain_usesRequestHost() {
        request("http", "localhost", 9698);
        assertThat(resolver("").baseUrl()).isEqualTo("http://localhost:9698");
        assertThat(resolver(null).baseUrl()).isEqualTo("http://localhost:9698");
        assertThat(resolver("   ").toAbsolute("/image/44/event/a.jpg"))
                .isEqualTo("http://localhost:9698/image/44/event/a.jpg");
    }

    @Test
    void blankDomain_followsWhicheverHostTheCallerUsed() {
        request("http", "127.0.0.1", 9698);
        assertThat(resolver("").baseUrl()).isEqualTo("http://127.0.0.1:9698");
        request("http", "192.168.0.15", 9698);
        assertThat(resolver("").baseUrl()).isEqualTo("http://192.168.0.15:9698");
        request("http", "10.0.2.2", 9698);
        assertThat(resolver("").baseUrl()).isEqualTo("http://10.0.2.2:9698");
    }

    @Test
    void realDomain_isUsedEvenWhenRequestHostDiffers() {
        request("http", "localhost", 9698);
        assertThat(resolver("https://api.gatherly.example").baseUrl()).isEqualTo("https://api.gatherly.example");
        assertThat(resolver("https://api.gatherly.example/").toAbsolute("/image/1/event/a.jpg"))
                .isEqualTo("https://api.gatherly.example/image/1/event/a.jpg");
    }

    @Test
    void realDomain_withoutRequest_isStillUsed() {
        assertThat(resolver("https://api.gatherly.example").baseUrl()).isEqualTo("https://api.gatherly.example");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://10.0.2.2:9698", "http://localhost:9698", "http://127.0.0.1:9698",
            "http://LOCALHOST:9698/", "http://127.0.1.1:8080", "http://[::1]:9698"
    })
    void loopbackOrEmulatorDomain_isReplacedByRequestHost(String domain) {
        request("http", "192.168.0.15", 9698);
        assertThat(resolver(domain).baseUrl()).isEqualTo("http://192.168.0.15:9698");
    }

    @Test
    void loopbackDomain_withoutRequest_fallsBackToConfiguredValue() {
        assertThat(resolver("http://10.0.2.2:9698").baseUrl()).isEqualTo("http://10.0.2.2:9698");
        assertThat(resolver("").baseUrl()).isEmpty();
        assertThat(resolver("").toAbsolute("/image/a.jpg")).isEqualTo("/image/a.jpg");
    }

    @Test
    void forwardedProtoAndHost_areHonoured() {
        MockHttpServletRequest request = request("http", "127.0.0.1", 9698);
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "api.gatherly.example");
        assertThat(resolver("").baseUrl()).isEqualTo("https://api.gatherly.example");
        assertThat(resolver("http://10.0.2.2:9698").baseUrl()).isEqualTo("https://api.gatherly.example");
    }

    @Test
    void forwardedHostWithPort_andForwardedPort_areHonoured() {
        MockHttpServletRequest request = request("http", "127.0.0.1", 9698);
        request.addHeader("X-Forwarded-Host", "proxy.local:8443");
        request.addHeader("X-Forwarded-Proto", "https");
        assertThat(resolver("").baseUrl()).isEqualTo("https://proxy.local:8443");

        MockHttpServletRequest other = request("http", "127.0.0.1", 9698);
        other.addHeader("X-Forwarded-Host", "proxy.local");
        other.addHeader("X-Forwarded-Port", "8080");
        assertThat(resolver("").baseUrl()).isEqualTo("http://proxy.local:8080");
    }

    @Test
    void forwardedHeadersWithSeveralHops_useTheFirstValue() {
        MockHttpServletRequest request = request("http", "127.0.0.1", 9698);
        request.addHeader("X-Forwarded-Proto", "https, http");
        request.addHeader("X-Forwarded-Host", "public.example, internal.lb");
        assertThat(resolver("").baseUrl()).isEqualTo("https://public.example");
    }

    @Test
    void defaultPortsAreOmitted() {
        request("https", "api.example", 443);
        assertThat(resolver("").baseUrl()).isEqualTo("https://api.example");
        request("http", "api.example", 80);
        assertThat(resolver("").baseUrl()).isEqualTo("http://api.example");
    }

    @Test
    void join_keepsNullBlankAndAbsoluteValues() {
        assertThat(PublicUrlResolver.join("http://h", null)).isNull();
        assertThat(PublicUrlResolver.join("http://h", "")).isEmpty();
        assertThat(PublicUrlResolver.join("http://h", "https://cdn.example/a.jpg")).isEqualTo("https://cdn.example/a.jpg");
        assertThat(PublicUrlResolver.join("http://h", "image/a.jpg")).isEqualTo("http://h/image/a.jpg");
        assertThat(PublicUrlResolver.join(null, "/image/a.jpg")).isEqualTo("/image/a.jpg");
    }
}
