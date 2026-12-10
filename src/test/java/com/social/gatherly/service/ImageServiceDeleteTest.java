package com.social.gatherly.service;

import com.social.gatherly.configuration.GlobalConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

//삭제는 이미지 폴더 안의 파일만 지워야 합니다 (../ 경로, 외부 URL, 폴더 자체는 무시)
class ImageServiceDeleteTest {

    @TempDir Path root;
    Path imageDir;
    Path outside;
    ImageService imageService;

    @BeforeEach
    void setUp() throws Exception {
        imageDir = Files.createDirectories(root.resolve("images"));
        outside = Files.write(root.resolve("secret.txt"), new byte[]{1});
        GlobalConfig config = new GlobalConfig();
        config.setImageDir(imageDir.toString());
        imageService = new ImageService(config, null);
    }

    @Test
    void deletesFileInsideImageFolder() throws Exception {
        Path file = Files.createDirectories(imageDir.resolve("5/event")).resolve("a.png");
        Files.write(file, new byte[]{1});

        assertThat(imageService.deleteStoredImage("/image/5/event/a.png")).isTrue();
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void neverDeletesOutsideImageFolder() {
        assertThat(imageService.deleteStoredImage("/image/../secret.txt")).isFalse();
        assertThat(imageService.deleteStoredImage("/image/..\\secret.txt")).isFalse();
        assertThat(imageService.deleteStoredImage("https://example.com/image/../secret.txt")).isFalse();
        assertThat(imageService.deleteStoredImage("/image/")).isFalse();
        assertThat(imageService.deleteStoredImage(null)).isFalse();
        assertThat(Files.exists(outside)).isTrue();
        assertThat(Files.exists(imageDir)).isTrue();
    }

    @Test
    void missingFileIsIgnored() {
        assertThat(imageService.deleteStoredImage("/image/9/event/none.png")).isFalse();
        imageService.deleteEventImageDirectory(12345L);
        imageService.deleteUserImageDirectory(12345L);
    }

    @Test
    void deletesOnlyThatUsersFolder() throws Exception {
        Path mine = Files.createDirectories(imageDir.resolve("user/7"));
        Files.write(mine.resolve("p.png"), new byte[]{1});
        Path other = Files.createDirectories(imageDir.resolve("user/8"));
        Files.write(other.resolve("p.png"), new byte[]{1});

        imageService.deleteUserImageDirectory(7L);

        assertThat(Files.exists(mine)).isFalse();
        assertThat(Files.exists(other.resolve("p.png"))).isTrue();
    }
}
