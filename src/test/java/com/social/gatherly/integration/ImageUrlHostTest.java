package com.social.gatherly.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.Users;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//global.var.domain 이 비어 있으면 이벤트 상세의 이미지 URL 이 호출한 호스트를 따라가는지 (전체 필터 체인 포함)
@AutoConfigureMockMvc
class ImageUrlHostTest extends H2IntegrationTest {

    @DynamicPropertySource
    static void blankDomain(DynamicPropertyRegistry registry) {
        registry.add("global.var.domain", () -> "");
    }

    @Autowired MockMvc mockMvc;
    @Autowired TestData data;
    @Autowired ObjectMapper objectMapper;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    private static RequestPostProcessor host(String name, int port) {
        return request -> {
            request.setServerName(name);
            request.setServerPort(port);
            return request;
        };
    }

    private JsonNode eventDetail(Long eventId, Users caller, RequestPostProcessor host, String... headers) throws Exception {
        var builder = get("/api/event/{id}", eventId).with(user(caller.getEmail())).with(host);
        for (int i = 0; i < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        String json = mockMvc.perform(builder)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json);
    }

    private Event eventWithImage(Users host) {
        Event event = data.event(host, "host url test");
        data.image(event, IMAGE_DIR, "a.jpg");
        return event;
    }

    @Test
    void blankDomain_imageUrlsFollowTheRequestHost() throws Exception {
        Users host = data.user("hosturl@test.com", Role.USER);
        Event event = eventWithImage(host);
        String path = "/image/" + event.getEventId() + "/event/a.jpg";

        JsonNode viaLocalhost = eventDetail(event.getEventId(), host, host("localhost", 9698));
        assertThat(viaLocalhost.get("imageUrls").get(0).asText()).isEqualTo("http://localhost:9698" + path);
        assertThat(viaLocalhost.get("images").get(0).get("url").asText()).isEqualTo("http://localhost:9698" + path);
        assertThat(viaLocalhost.get("images").get(0).get("displayUrl").asText()).startsWith("http://localhost:9698/image/");
        assertThat(viaLocalhost.get("images").get(0).get("thumbnailUrl").asText()).startsWith("http://localhost:9698/image/");

        JsonNode viaLoopbackIp = eventDetail(event.getEventId(), host, host("127.0.0.1", 9698));
        assertThat(viaLoopbackIp.get("imageUrls").get(0).asText()).isEqualTo("http://127.0.0.1:9698" + path);

        JsonNode viaLan = eventDetail(event.getEventId(), host, host("192.168.0.15", 9698));
        assertThat(viaLan.get("imageUrls").get(0).asText()).isEqualTo("http://192.168.0.15:9698" + path);
    }

    @Test
    void forwardedHeaders_areAppliedThroughTheFilterChain() throws Exception {
        Users host = data.user("fwd@test.com", Role.USER);
        Event event = eventWithImage(host);
        String path = "/image/" + event.getEventId() + "/event/a.jpg";

        JsonNode json = eventDetail(event.getEventId(), host, host("127.0.0.1", 9698),
                "X-Forwarded-Proto", "https",
                "X-Forwarded-Host", "api.gatherly.example");
        assertThat(json.get("imageUrls").get(0).asText()).isEqualTo("https://api.gatherly.example" + path);
    }
}
