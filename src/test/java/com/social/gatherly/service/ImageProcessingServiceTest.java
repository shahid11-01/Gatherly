package com.social.gatherly.service;

import com.social.gatherly.configuration.GlobalConfig;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.support.TestImages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//리사이즈 결과 크기, EXIF 방향, 메타데이터 제거, 내용 기반 이미지 검사
class ImageProcessingServiceTest {

    @TempDir Path imageDir;
    ImageService imageService;
    ImageProcessingService processing;

    @BeforeEach
    void setUp() {
        GlobalConfig config = new GlobalConfig();
        config.setImageDir(imageDir.toString());
        imageService = new ImageService(config, null);
        processing = new ImageProcessingService(imageService, null, Runnable::run);
    }

    private Path write(String name, byte[] bytes) throws Exception {
        Path file = Files.createDirectories(imageDir.resolve("1/event")).resolve(name);
        return Files.write(file, bytes);
    }

    @Test
    void phonePhoto_isResizedTo1600AndThumbnail400_withOrientationAppliedAndNoExif() throws Exception {
        //4032x3024 가로 사진 + Orientation=6 → 보이는 방향은 세로 (3024x4032)
        Path original = write("photo.jpg", TestImages.jpegWithOrientation(4032, 3024, 6));

        ImageProcessingService.Variants variants = processing.createVariants(original);

        BufferedImage display = ImageIO.read(variants.display().toFile());
        BufferedImage thumb = ImageIO.read(variants.thumbnail().toFile());
        assertThat(display.getWidth()).isEqualTo(1200);
        assertThat(display.getHeight()).isEqualTo(1600);
        assertThat(thumb.getWidth()).isEqualTo(300);
        assertThat(thumb.getHeight()).isEqualTo(400);
        assertThat(variants.display().getFileName().toString()).isEqualTo("photo.display.jpg");
        assertThat(variants.thumbnail().getFileName().toString()).isEqualTo("photo.thumb.jpg");
        assertThat(TestImages.hasExif(Files.readAllBytes(original))).isTrue();
        assertThat(TestImages.hasExif(Files.readAllBytes(variants.display()))).isFalse();
        assertThat(TestImages.hasExif(Files.readAllBytes(variants.thumbnail()))).isFalse();
        assertThat(Files.size(variants.display())).isLessThan(Files.size(original));
        assertThat(Files.size(variants.thumbnail())).isLessThan(Files.size(variants.display()));
    }

    @Test
    void smallImage_isNotUpscaled() throws Exception {
        Path original = write("small.jpg", TestImages.jpeg(300, 200));

        ImageProcessingService.Variants variants = processing.createVariants(original);

        BufferedImage display = ImageIO.read(variants.display().toFile());
        assertThat(display.getWidth()).isEqualTo(300);
        assertThat(display.getHeight()).isEqualTo(200);
        //400px 이하라 썸네일 파일을 따로 만들지 않고 상세용 파일을 같이 씁니다
        assertThat(variants.thumbnail()).isEqualTo(variants.display());
    }

    @Test
    void expiredStagedImagesAreCleanedUp_freshOnesAreKept() throws Exception {
        Path dir = Files.createDirectories(imageDir.resolve("staging/7"));
        Path old = Files.write(dir.resolve("00000000-0000-0000-0000-000000000001.jpg"), new byte[]{1});
        Path fresh = Files.write(dir.resolve("00000000-0000-0000-0000-000000000002.jpg"), new byte[]{1});
        Files.setLastModifiedTime(old, java.nio.file.attribute.FileTime.from(java.time.Instant.now().minus(java.time.Duration.ofHours(25))));

        assertThat(imageService.cleanupStaging(java.time.Instant.now().minus(ImageService.STAGED_TTL))).isEqualTo(1);
        assertThat(Files.exists(old)).isFalse();
        assertThat(Files.exists(fresh)).isTrue();
    }

    @Test
    void transparentPng_becomesJpegOnWhite() throws Exception {
        Path original = write("logo.png", TestImages.pngWithAlpha(800, 400));

        ImageProcessingService.Variants variants = processing.createVariants(original);

        BufferedImage display = ImageIO.read(variants.display().toFile());
        assertThat(display.getWidth()).isEqualTo(800);
        assertThat(display.getColorModel().hasAlpha()).isFalse();
        //모서리는 투명했던 부분 → 흰색에 가까움 (JPEG 손실 허용)
        int corner = display.getRGB(2, 2);
        assertThat((corner >> 16) & 0xFF).isGreaterThan(240);
        assertThat(corner & 0xFF).isGreaterThan(240);
    }

    @Test
    void nonImage_isRejectedByContent_evenWithImageNameAndType() {
        MockMultipartFile fake = new MockMultipartFile("images", "photo.jpg", "image/jpeg", TestImages.fakeJpeg());

        assertThatThrownBy(() -> imageService.inspect(fake))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_IMAGE_TYPE);
    }

    @Test
    void heic_isRejectedWithUnsupportedFormat() {
        MockMultipartFile heic = new MockMultipartFile("images", "IMG_1.heic", "image/heic", TestImages.heicHeader());

        assertThatThrownBy(() -> imageService.inspect(heic))
                .isInstanceOf(BadRequestException.class)
                .extracting(e -> ((BadRequestException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNSUPPORTED_IMAGE_FORMAT);
    }

    @Test
    void jpegMagicWithBrokenHeader_isRejected() {
        byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02};
        MockMultipartFile file = new MockMultipartFile("images", "a.jpg", "image/jpeg", broken);

        assertThatThrownBy(() -> imageService.inspect(file)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void contentDecidesFormat_notExtensionOrContentType() throws Exception {
        //Android 피커는 HEIC 를 JPEG 로 다시 인코딩하면서 이름은 .heic 로 둡니다
        MockMultipartFile reencoded = new MockMultipartFile("images", "IMG_2.heic", "image/heic", TestImages.jpeg(10, 10));
        assertThat(imageService.inspect(reencoded)).isEqualTo(ImageFormat.JPEG);
        assertThat(ImageService.withExtension("IMG_2.heic", ImageFormat.JPEG)).isEqualTo("IMG_2.jpg");
        //이름/타입이 없어도 내용이 PNG 면 허용
        MockMultipartFile noName = new MockMultipartFile("images", null, "application/octet-stream", TestImages.pngWithAlpha(10, 10));
        assertThat(imageService.inspect(noName)).isEqualTo(ImageFormat.PNG);
    }
}
