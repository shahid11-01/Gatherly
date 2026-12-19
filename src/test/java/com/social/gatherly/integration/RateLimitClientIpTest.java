package com.social.gatherly.integration;

import com.social.gatherly.service.RefreshTokenService;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

//실제 Tomcat(RANDOM_PORT) 으로 X-Forwarded-For 처리를 확인합니다 (MockMvc 는 Tomcat RemoteIpValve 를 거치지 않음).
//- 믿을 수 있는 프록시(internal-proxies)에서 온 요청: X-Forwarded-For 의 IP 별로 따로 제한
//- 그 밖의 곳에서 온 요청: 클라이언트가 X-Forwarded-For 를 바꿔도 같은 IP(접속 주소)로 제한 -> 우회 불가
//테스트 클라이언트는 127.0.0.1 에서 접속합니다.
class RateLimitClientIpTest {

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
            "spring.datasource.url=jdbc:h2:mem:gatherly_ip_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "admin.email=",
            "global.var.domain=http://test-host",
            //실제 이미지 폴더(C:/Gatherly)는 건드리지 않습니다
            "global.var.image-dir=${java.io.tmpdir}/gatherly-ip-test-images",
            "server.forward-headers-strategy=native",
            "rate-limit.enabled=true",
            "rate-limit.login.capacity=2",
            "rate-limit.login.period=1m"
    })
    abstract static class Base {
        @MockitoBean
        RefreshTokenService refreshTokenService;

        @LocalServerPort
        int port;

        private final HttpClient http = HttpClient.newHttpClient();

        int signin(String forwardedFor) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/signin"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"nobody@example.test\",\"password\":\"wrong\"}"));
            if (forwardedFor != null) {
                request.header("X-Forwarded-For", forwardedFor);
            }
            return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    //127.0.0.1 이 믿을 수 있는 프록시 (Caddy 역할)
    @Nested
    @TestPropertySource(properties = "server.tomcat.remoteip.internal-proxies=127\\.0\\.0\\.1")
    class FromTrustedProxy extends Base {
        @Test
        void eachForwardedClientIpHasItsOwnLimit() throws Exception {
            assertThat(signin("198.51.100.1")).isEqualTo(401);
            assertThat(signin("198.51.100.1")).isEqualTo(401);
            assertThat(signin("198.51.100.1")).isEqualTo(429);
            //다른 실제 클라이언트는 영향 없음
            assertThat(signin("198.51.100.2")).isEqualTo(401);
            //클라이언트가 앞에 가짜 IP 를 붙여도 프록시가 붙인 오른쪽 IP 가 쓰입니다
            assertThat(signin("203.0.113.99, 198.51.100.1")).isEqualTo(429);
        }
    }

    //127.0.0.1 이 프록시가 아님 (인터넷에서 직접 들어온 요청과 같음)
    @Nested
    @TestPropertySource(properties = "server.tomcat.remoteip.internal-proxies=10\\.255\\.255\\.254")
    class FromUntrustedClient extends Base {
        @Test
        void spoofedForwardedForIsIgnored() throws Exception {
            assertThat(signin("198.51.100.1")).isEqualTo(401);
            assertThat(signin("198.51.100.2")).isEqualTo(401);
            assertThat(signin("198.51.100.3")).isEqualTo(429);
            assertThat(signin(null)).isEqualTo(429);
        }
    }
}
