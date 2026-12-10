package com.social.gatherly.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageServiceFileNameTest {

    @Test
    void keepsNormalNames() {
        assertThat(ImageService.safeFileName("photo-1.png")).isEqualTo("photo-1.png");
    }

    @Test
    void stripsPathTraversal() {
        assertThat(ImageService.safeFileName("../../Windows/evil.png")).isEqualTo("evil.png");
        assertThat(ImageService.safeFileName("..\\..\\evil.png")).isEqualTo("evil.png");
        assertThat(ImageService.safeFileName("C:\\Users\\a\\pic.jpg")).isEqualTo("pic.jpg");
    }

    @Test
    void replacesUnsafeCharactersAndHandlesEmpty() {
        assertThat(ImageService.safeFileName("내 사진.png")).isEqualTo("____.png");
        assertThat(ImageService.safeFileName("..")).isEqualTo("image");
        assertThat(ImageService.safeFileName("")).isEqualTo("image");
        assertThat(ImageService.safeFileName(null)).isEqualTo("image");
    }
}
