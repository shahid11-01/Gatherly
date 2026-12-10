package com.social.gatherly.controller;

import com.social.gatherly.configuration.GlobalConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

//이미지 서빙 경로 처리 단위 테스트 (DB/Redis 불필요)
//- 앱은 공백/한글 파일명을 퍼센트 인코딩해서 요청하므로 디코딩 후 파일을 찾아야 합니다
//- 디코딩 후에도 이미지 폴더 밖(../)은 절대 내려주지 않습니다
class ImageControllerPathTest {

    @TempDir
    Path root;

    Path imageDir;
    ImageController controller;

    @BeforeEach
    void setUp() throws Exception {
        imageDir = Files.createDirectories(root.resolve("images"));
        Files.createDirectories(imageDir.resolve("1").resolve("event"));
        Files.write(imageDir.resolve("1").resolve("event").resolve("my photo 사진.JPG"), new byte[]{1, 2, 3});
        Files.write(imageDir.resolve("1").resolve("event").resolve("plain.png"), new byte[]{1, 2, 3});
        Files.write(root.resolve("secret.txt"), new byte[]{9});

        GlobalConfig config = new GlobalConfig();
        config.setImageDir(imageDir.toString());
        controller = new ImageController(config);
    }

    private ResponseEntity<Resource> get(String rawUri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", rawUri);
        request.setRequestURI(rawUri);
        return controller.getImage(request);
    }

    @Test
    void plainName_isServed() throws Exception {
        ResponseEntity<Resource> response = get("/image/1/event/plain.png");
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).hasToString("image/png");
    }

    @Test
    void percentEncodedSpaceAndKoreanName_isServed_withJpegTypeForUppercaseExtension() throws Exception {
        ResponseEntity<Resource> response = get("/image/1/event/my%20photo%20%EC%82%AC%EC%A7%84.JPG");
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).hasToString("image/jpeg");
    }

    @Test
    void encodedTraversal_isNotServed() throws Exception {
        assertThat(get("/image/..%2Fsecret.txt").getStatusCode().value()).isEqualTo(404);
        assertThat(get("/image/%2E%2E/secret.txt").getStatusCode().value()).isEqualTo(404);
        assertThat(get("/image/1/../../secret.txt").getStatusCode().value()).isEqualTo(404);
        assertThat(get("/image/..%5Csecret.txt").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void directory_isNotServed() throws Exception {
        assertThat(get("/image/1/event").getStatusCode().value()).isEqualTo(404);
    }
}
