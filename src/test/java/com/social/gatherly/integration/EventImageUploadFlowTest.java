package com.social.gatherly.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Event;
import com.social.gatherly.entity.EventImageEntity;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.EventImageRepository;
import com.social.gatherly.repository.EventRepository;
import com.social.gatherly.service.DeletionService;
import com.social.gatherly.support.H2IntegrationTest;
import com.social.gatherly.support.TestData;
import com.social.gatherly.support.TestImages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//이미지 업로드 전체 흐름: 미리 올리기 → 이벤트 생성(한 트랜잭션) → 백그라운드 리사이즈 → 삭제 시 모든 버전 정리
@AutoConfigureMockMvc
class EventImageUploadFlowTest extends H2IntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired TestData data;
    @Autowired ObjectMapper objectMapper;
    @Autowired EventRepository eventRepository;
    @Autowired EventImageRepository imageRepository;
    @Autowired DeletionService deletionService;

    @AfterEach
    void cleanUp() {
        data.clear();
    }

    private static MockMultipartFile jpegPart(String name) {
        return new MockMultipartFile("images", name, "image/jpeg", TestImages.jpeg(2400, 1800));
    }

    private List<String> stage(Users user, MockMultipartFile... files) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/event/staged-images");
        for (MockMultipartFile file : files) {
            request.file(file);
        }
        String body = mockMvc.perform(request.with(user(user.getEmail())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> tokens = new ArrayList<>();
        objectMapper.readTree(body).forEach(node -> tokens.add(node.get("token").asText()));
        return tokens;
    }

    private String createJson(String title, List<String> tokens) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "title", title,
                "description", "설명 한글 Azərbaycan",
                "startDate", LocalDateTime.now().plusDays(1).withNano(0).toString(),
                "endDate", LocalDateTime.now().plusDays(2).withNano(0).toString(),
                "maxParticipants", 10,
                "category", "TECH",
                "imageTokens", tokens));
    }

    private Path stagingDir(Users user) {
        return IMAGE_DIR.resolve("staging").resolve(String.valueOf(user.getUserId()));
    }

    private static long fileCount(Path dir) throws Exception {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.count();
        }
    }

    private static Path file(String url) {
        return IMAGE_DIR.resolve(url.trim().substring("/image/".length()));
    }

    //백그라운드 처리(스레드 2개)가 끝날 때까지 기다립니다
    private List<EventImageEntity> awaitProcessed(Long eventId, int expected) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            List<EventImageEntity> rows = imageRepository.findByEventEventIdOrderByEventImageIdAsc(eventId);
            if (rows.size() == expected && rows.stream().allMatch(r -> r.getThumbnailUrl() != null)) {
                return rows;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("images were not processed in time");
    }

    @Test
    void stageThenCreate_attachesAllImagesInOneTransaction_andProcessesThemAfterCommit() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        List<String> tokens = stage(host, jpegPart("a.jpg"), jpegPart("b.jpg"), jpegPart("c.jpg"));
        assertThat(tokens).hasSize(3);
        assertThat(fileCount(stagingDir(host))).isEqualTo(3);

        String id = mockMvc.perform(post("/api/event/create").with(user(host.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson("한글 이벤트", tokens)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Long eventId = Long.valueOf(id);

        //파일은 staging 에서 이벤트 폴더로 이동, 행 3개
        assertThat(fileCount(stagingDir(host))).isZero();
        List<EventImageEntity> rows = awaitProcessed(eventId, 3);
        for (EventImageEntity row : rows) {
            assertThat(Files.exists(file(row.getEventImageUrl()))).isTrue();
            assertThat(Files.exists(file(row.getNormalizedUrl()))).isTrue();
            assertThat(Files.exists(file(row.getThumbnailUrl()))).isTrue();
            //2400x1800 → 1600x1200 / 400x300
            assertThat(javax.imageio.ImageIO.read(file(row.getNormalizedUrl()).toFile()).getWidth()).isEqualTo(1600);
            assertThat(javax.imageio.ImageIO.read(file(row.getThumbnailUrl()).toFile()).getWidth()).isEqualTo(400);
        }

        //응답: 기존 imageUrls 그대로 + images[].displayUrl/thumbnailUrl 추가, 한글 제목 유지
        String json = mockMvc.perform(get("/api/event/{id}", eventId).with(user(host.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("한글 이벤트"))
                .andExpect(jsonPath("$.imageUrls.length()").value(3))
                .andExpect(jsonPath("$.images.length()").value(3))
                .andReturn().getResponse().getContentAsString();
        JsonNode first = objectMapper.readTree(json).get("images").get(0);
        assertThat(first.get("url").asText()).isEqualTo(objectMapper.readTree(json).get("imageUrls").get(0).asText());
        assertThat(first.get("displayUrl").asText()).startsWith("http://test-host/image/" + eventId + "/event/").endsWith(".display.jpg");
        assertThat(first.get("thumbnailUrl").asText()).endsWith(".thumb.jpg");

        //목록도 썸네일을 내려줍니다
        mockMvc.perform(get("/api/event/eventAll/0").with(user(host.getEmail())))
                .andExpect(jsonPath("$.events[0].images[0].thumbnailUrl").value(first.get("thumbnailUrl").asText()));
    }

    @Test
    void createWithUnknownToken_createsNothing_andKeepsStagedFilesForRetry() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        List<String> tokens = new ArrayList<>(stage(host, jpegPart("a.jpg"), jpegPart("b.jpg")));
        tokens.add("00000000-0000-0000-0000-000000000000");

        mockMvc.perform(post("/api/event/create").with(user(host.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson("x", tokens)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STAGED_IMAGE_NOT_FOUND"));

        assertThat(eventRepository.count()).isZero();
        assertThat(imageRepository.count()).isZero();
        assertThat(fileCount(stagingDir(host))).isEqualTo(2);
    }

    @Test
    void otherUsersToken_cannotBeClaimed() throws Exception {
        Users owner = data.user("owner@test.com", Role.USER);
        Users thief = data.user("thief@test.com", Role.USER);
        List<String> tokens = stage(owner, jpegPart("a.jpg"));

        mockMvc.perform(post("/api/event/create").with(user(thief.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson("x", tokens)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STAGED_IMAGE_NOT_FOUND"));
        assertThat(eventRepository.count()).isZero();
    }

    @Test
    void stagedImagesAreNotPublic() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        String token = stage(host, jpegPart("a.jpg")).get(0);

        mockMvc.perform(get("/image/staging/{u}/{f}", host.getUserId(), token + ".jpg"))
                .andExpect(status().isNotFound());
    }

    @Test
    void multiImageUpload_savesAllRowsAndProcessesEachImage() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");

        MockMultipartHttpServletRequestBuilder request = multipart("/api/event/{id}/images", event.getEventId());
        for (int i = 0; i < 5; i++) {
            request.file(jpegPart("photo" + i + ".jpg"));
        }
        mockMvc.perform(request.with(user(host.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].url").exists())
                .andExpect(jsonPath("$[0].displayUrl").exists())
                .andExpect(jsonPath("$[0].thumbnailUrl").exists());

        assertThat(awaitProcessed(event.getEventId(), 5)).hasSize(5);
    }

    @Test
    void nonImageUpload_isRejected_andNothingIsSaved() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        Event event = data.event(host, "Party");

        mockMvc.perform(multipart("/api/event/{id}/images", event.getEventId())
                        .file(jpegPart("ok.jpg"))
                        .file(new MockMultipartFile("images", "evil.jpg", "image/jpeg", TestImages.fakeJpeg()))
                        .with(user(host.getEmail())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_TYPE"));
        mockMvc.perform(multipart("/api/event/staged-images")
                        .file(new MockMultipartFile("images", "IMG.heic", "image/heic", TestImages.heicHeader()))
                        .with(user(host.getEmail())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_IMAGE_FORMAT"));

        assertThat(imageRepository.count()).isZero();
        assertThat(fileCount(IMAGE_DIR.resolve(String.valueOf(event.getEventId())).resolve("event"))).isZero();
        assertThat(fileCount(stagingDir(host))).isZero();
    }

    @Test
    void deleteEvent_removesOriginalNormalizedAndThumbnail() throws Exception {
        Users host = data.user("host@test.com", Role.USER);
        List<String> tokens = stage(host, jpegPart("a.jpg"), jpegPart("b.jpg"));
        Long eventId = Long.valueOf(mockMvc.perform(post("/api/event/create").with(user(host.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson("del", tokens)))
                .andReturn().getResponse().getContentAsString());
        List<Path> files = new ArrayList<>();
        for (EventImageEntity row : awaitProcessed(eventId, 2)) {
            files.add(file(row.getEventImageUrl()));
            files.add(file(row.getNormalizedUrl()));
            files.add(file(row.getThumbnailUrl()));
        }
        //하나는 미리 지워 둡니다: 없는 파일이 삭제를 막으면 안 됩니다
        Files.delete(files.get(1));

        mockMvc.perform(delete("/api/event/delete/{id}", eventId).with(user(host.getEmail())))
                .andExpect(status().isOk());

        assertThat(imageRepository.count()).isZero();
        assertThat(files).allMatch(f -> !Files.exists(f));
        assertThat(Files.exists(IMAGE_DIR.resolve(String.valueOf(eventId)))).isFalse();
    }

    @Test
    void deleteUser_removesAllVersionsAndStagedImages() throws Exception {
        Users admin = data.user("admin@test.com", Role.ADMIN);
        Users victim = data.user("victim@test.com", Role.USER);
        List<String> tokens = stage(victim, jpegPart("a.jpg"));
        Long eventId = Long.valueOf(mockMvc.perform(post("/api/event/create").with(user(victim.getEmail()))
                        .contentType(MediaType.APPLICATION_JSON).content(createJson("v", tokens)))
                .andReturn().getResponse().getContentAsString());
        EventImageEntity row = awaitProcessed(eventId, 1).get(0);
        //이벤트에 연결하지 않은 미리 올린 이미지도 하나
        stage(victim, jpegPart("left.jpg"));

        deletionService.deleteUser(victim.getUserId(), admin.getEmail());

        assertThat(Files.exists(file(row.getEventImageUrl()))).isFalse();
        assertThat(Files.exists(file(row.getNormalizedUrl()))).isFalse();
        assertThat(Files.exists(file(row.getThumbnailUrl()))).isFalse();
        assertThat(Files.exists(stagingDir(victim))).isFalse();
        assertThat(imageRepository.count()).isZero();
    }
}
