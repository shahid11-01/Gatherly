package com.social.gatherly.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

//파일 앞부분(매직 넘버)으로 판별한 실제 이미지 형식.
//확장자와 Content-Type 은 클라이언트가 정하는 값이라 믿지 않습니다 (예: 이름만 .jpg 인 HTML, 확장자는 .heic 인데 내용은 JPEG).
@Getter
@RequiredArgsConstructor
public enum ImageFormat {
    JPEG("jpg", true),
    PNG("png", true),
    GIF("gif", true),
    WEBP("webp", true),
    BMP("bmp", true),
    //HEIC/HEIF: 실제 이미지이지만 서버(ImageIO)가 읽을 수 없어 거부합니다 (UNSUPPORTED_IMAGE_FORMAT)
    HEIF("heic", false),
    UNKNOWN("", false);

    //저장 파일 확장자 (ImageController 가 이 확장자로 Content-Type 을 정합니다)
    private final String extension;
    //서버가 읽고 리사이즈할 수 있는 형식인지
    private final boolean readable;

    //판별에 필요한 최소 바이트 수
    public static final int HEADER_BYTES = 32;

    public static ImageFormat detect(byte[] h) {
        if (h == null) {
            return UNKNOWN;
        }
        if (startsWith(h, 0, 0xFF, 0xD8, 0xFF)) {
            return JPEG;
        }
        if (startsWith(h, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return PNG;
        }
        if (ascii(h, 0, "GIF87a") || ascii(h, 0, "GIF89a")) {
            return GIF;
        }
        if (ascii(h, 0, "RIFF") && ascii(h, 8, "WEBP")) {
            return WEBP;
        }
        if (ascii(h, 0, "BM") && h.length >= 26) {
            return BMP;
        }
        //ISO BMFF: [4바이트 크기]"ftyp"[brand]
        if (ascii(h, 4, "ftyp") && h.length >= 12) {
            String brand = new String(Arrays.copyOfRange(h, 8, 12), StandardCharsets.US_ASCII);
            if (brand.startsWith("hei") || brand.startsWith("hev") || brand.equals("mif1") || brand.equals("msf1")
                    || brand.equals("avif") || brand.equals("avis")) {
                return HEIF;
            }
        }
        return UNKNOWN;
    }

    private static boolean startsWith(byte[] h, int offset, int... expected) {
        if (h.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((h[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean ascii(byte[] h, int offset, String expected) {
        return startsWith(h, offset, expected.chars().toArray());
    }
}
