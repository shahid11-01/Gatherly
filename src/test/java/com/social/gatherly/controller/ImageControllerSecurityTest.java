package com.social.gatherly.controller;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

//업로드된 이미지는 토큰 없이 읽을 수 있어야 합니다 (앱의 Image 컴포넌트는 Authorization 헤더를 보낼 수 없음).
//쓰기 요청은 공개되지 않아야 합니다. (MySQL, Redis 필요)
@SpringBootTest
@AutoConfigureMockMvc
class ImageControllerSecurityTest {

    @TempDir
    static Path imageDir;

    @Autowired MockMvc mockMvc;

    @DynamicPropertySource
    static void imageDirProperty(DynamicPropertyRegistry registry) {
        registry.add("global.var.image-dir", () -> imageDir.toString());
    }

    @BeforeAll
    static void createImage() throws Exception {
        Path dir = Files.createDirectories(imageDir.resolve("1").resolve("event"));
        //1x1 PNG
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");
        Files.write(dir.resolve("test.png"), png);
    }

    @Test
    void image_withoutToken_isServed() throws Exception {
        mockMvc.perform(get("/image/1/event/test.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));
    }

    @Test
    void missingImage_withoutToken_isNotFoundNotForbidden() throws Exception {
        mockMvc.perform(get("/image/1/event/missing.png")).andExpect(status().isNotFound());
    }

    @Test
    void writeToImagePath_withoutToken_isForbidden() throws Exception {
        mockMvc.perform(post("/image/1/event/test.png")).andExpect(status().isForbidden());
    }
}
