package com.social.gatherly.support;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

//테스트용 실제 이미지 바이트
public final class TestImages {

    private TestImages() {
    }

    public static byte[] jpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, width / 2, height / 4);
        g.dispose();
        return encode(image, "jpg");
    }

    //투명 배경 위에 빨간 사각형 (가운데만 불투명)
    public static byte[] pngWithAlpha(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(width / 4, height / 4, width / 2, height / 2);
        g.dispose();
        return encode(image, "png");
    }

    //EXIF Orientation 태그를 가진 JPEG (6 = 시계 방향 90도 회전해서 보여줘야 함)
    public static byte[] jpegWithOrientation(int width, int height, int orientation) {
        byte[] jpeg = jpeg(width, height);
        try {
            ByteArrayOutputStream tiff = new ByteArrayOutputStream();
            DataOutputStream d = new DataOutputStream(tiff);
            d.writeBytes("MM");
            d.writeShort(42);
            d.writeInt(8);
            d.writeShort(1);
            d.writeShort(0x0112);
            d.writeShort(3);
            d.writeInt(1);
            d.writeShort(orientation);
            d.writeShort(0);
            d.writeInt(0);
            byte[] t = tiff.toByteArray();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(jpeg, 0, 2);
            int length = 2 + 6 + t.length;
            out.write(0xFF);
            out.write(0xE1);
            out.write(length >> 8);
            out.write(length & 0xFF);
            out.write("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1));
            out.write(t);
            out.write(jpeg, 2, jpeg.length - 2);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    //HEIC 파일의 앞부분 (ftyp heic). 서버가 읽을 수 없는 실제 이미지 형식의 예
    public static byte[] heicHeader() {
        byte[] bytes = new byte[64];
        byte[] head = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0, 'm', 'i', 'f', '1', 'h', 'e', 'i', 'c'};
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    //JPEG 파일인 척하는 HTML
    public static byte[] fakeJpeg() {
        return "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
    }

    //APP1(EXIF) 마커가 있는지
    public static boolean hasExif(byte[] jpeg) {
        for (int i = 2; i + 9 < jpeg.length; i++) {
            if ((jpeg[i] & 0xFF) == 0xFF && (jpeg[i + 1] & 0xFF) == 0xE1
                    && jpeg[i + 4] == 'E' && jpeg[i + 5] == 'x' && jpeg[i + 6] == 'i' && jpeg[i + 7] == 'f') {
                return true;
            }
        }
        return false;
    }

    private static byte[] encode(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
