package com.social.gatherly.service;

import com.social.gatherly.configuration.PerfLog;
import com.social.gatherly.repository.EventImageRepository;
import lombok.extern.slf4j.Slf4j;
import net.coobird.thumbnailator.Thumbnails;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

//업로드된 이벤트 이미지의 상세용(정규화) / 목록용(썸네일) 버전을 만듭니다.
//이벤트 생성 응답을 늦추지 않도록 커밋 후 별도 스레드(imageProcessingExecutor)에서 실행합니다.
//처리 전이거나 실패하면 컬럼이 null 로 남고, 응답은 원본 경로로 대신합니다 (EventImageEntity.displayPath/thumbnailPath).
@Slf4j
@Service
public class ImageProcessingService {

    static final int DISPLAY_MAX = 1600;
    static final float DISPLAY_QUALITY = 0.8f;
    static final int THUMB_MAX = 400;
    static final float THUMB_QUALITY = 0.8f;
    //이보다 큰 이미지는 처리하지 않고 원본을 그대로 씁니다 (디코딩 메모리 보호)
    static final long MAX_PIXELS = 100_000_000L;

    static final String DISPLAY_SUFFIX = ".display.jpg";
    static final String THUMB_SUFFIX = ".thumb.jpg";

    private final ImageService imageService;
    private final EventImageRepository eventImageRepository;
    private final Executor executor;

    @Autowired
    public ImageProcessingService(ImageService imageService, EventImageRepository eventImageRepository) {
        this(imageService, eventImageRepository, newExecutor());
    }

    //테스트용: 실행기를 직접 넘깁니다 (예: Runnable::run 으로 동기 실행)
    ImageProcessingService(ImageService imageService, EventImageRepository eventImageRepository, Executor executor) {
        this.imageService = imageService;
        this.eventImageRepository = eventImageRepository;
        this.executor = executor;
    }

    //스레드 2개: 디코딩은 CPU/메모리를 많이 써서 동시에 너무 많이 돌리지 않습니다.
    //대기열이 가득 차면 거부 → submit() 이 기록만 하고 원본을 계속 사용합니다.
    private static ThreadPoolTaskExecutor newExecutor() {
        ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(2);
        pool.setQueueCapacity(500);
        pool.setThreadNamePrefix("image-proc-");
        pool.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        //종료 시 진행 중인 작업은 끝내고 내려갑니다
        pool.setWaitForTasksToCompleteOnShutdown(true);
        pool.setAwaitTerminationSeconds(20);
        pool.initialize();
        return pool;
    }

    @PreDestroy
    void shutdown() {
        if (executor instanceof ThreadPoolTaskExecutor pool) {
            pool.shutdown();
        }
    }

    public record Variants(Path display, Path thumbnail) {
    }

    //트랜잭션 안이면 커밋된 뒤에, 아니면 바로 처리를 예약합니다 (롤백된 이미지는 처리하지 않음)
    public void processAfterCommit(List<Long> imageIds) {
        if (imageIds.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    imageIds.forEach(ImageProcessingService.this::submit);
                }
            });
        } else {
            imageIds.forEach(this::submit);
        }
    }

    private void submit(Long imageId) {
        try {
            executor.execute(() -> processQuietly(imageId));
        } catch (RejectedExecutionException e) {
            //대기열이 가득 참 (서버 종료 중 등): 원본으로 계속 동작합니다
            log.warn("이미지 처리를 예약하지 못했습니다 (imageId={}): 원본을 사용합니다", imageId);
        }
    }

    private void processQuietly(Long imageId) {
        try {
            process(imageId);
        } catch (Exception e) {
            //큰 스택 트레이스 없이 한 줄만 남깁니다. 앱은 원본 이미지를 계속 사용합니다.
            log.warn("이미지 처리 실패 (imageId={}): {}: {}", imageId, e.getClass().getSimpleName(), e.getMessage());
        }
    }

    //이미지 한 장 처리 후 행을 갱신합니다. 그 사이 이미지/이벤트가 삭제되었으면 만든 파일을 지우고 false.
    public boolean process(Long imageId) throws IOException {
        long start = System.nanoTime();
        String originalUrl = eventImageRepository.findOriginalUrlById(imageId).map(String::trim).orElse(null);
        Path original = imageService.resolveStoredImage(originalUrl);
        if (original == null || !Files.isRegularFile(original)) {
            return false;
        }
        Variants variants = createVariants(original);
        String displayUrl = siblingUrl(originalUrl, variants.display());
        String thumbnailUrl = siblingUrl(originalUrl, variants.thumbnail());
        if (eventImageRepository.updateVariants(imageId, displayUrl, thumbnailUrl) == 0) {
            deleteQuietly(variants.display());
            deleteQuietly(variants.thumbnail());
            //이벤트 폴더가 이미 지워졌다면 처리 중에 다시 생긴 빈 폴더도 정리합니다 (비어 있지 않으면 그대로 둠)
            deleteIfEmpty(original.getParent());
            deleteIfEmpty(original.getParent().getParent());
            return false;
        }
        if (PerfLog.enabled()) {
            PerfLog.LOG.debug("image processed id={} ({} bytes -> display {} bytes, thumb {} bytes) in {} ms",
                    imageId, Files.size(original), Files.size(variants.display()), Files.size(variants.thumbnail()),
                    PerfLog.msSince(start));
        }
        return true;
    }

    //원본 옆에 {이름}.display.jpg (긴 변 ≤ 1600) 와 {이름}.thumb.jpg (긴 변 ≤ 400) 를 만듭니다.
    //EXIF 방향을 적용하고(Thumbnailator 기본값), 메타데이터(EXIF/GPS 등) 없이 JPEG 로 저장합니다. 확대는 하지 않습니다.
    public Variants createVariants(Path original) throws IOException {
        int[] size;
        try (InputStream in = Files.newInputStream(original)) {
            size = ImageService.readDimensions(in);
        }
        if (size == null) {
            throw new IOException("unreadable image");
        }
        if ((long) size[0] * size[1] > MAX_PIXELS) {
            throw new IOException("image too large to process: " + size[0] + "x" + size[1]);
        }

        double displayScale = Math.min(1.0, DISPLAY_MAX / (double) Math.max(size[0], size[1]));
        BufferedImage display = toRgb(Thumbnails.of(original.toFile())
                .scale(displayScale)
                .useExifOrientation(true)
                .asBufferedImage());
        double thumbScale = Math.min(1.0, THUMB_MAX / (double) Math.max(display.getWidth(), display.getHeight()));

        String stem = stemOf(original.getFileName().toString());
        Path displayFile = original.resolveSibling(stem + DISPLAY_SUFFIX);
        writeJpeg(display, displayFile, DISPLAY_QUALITY);
        if (thumbScale >= 1.0) {
            //이미 400px 이하: 같은 내용의 파일을 하나 더 만들지 않고 상세용 파일을 썸네일로도 씁니다
            return new Variants(displayFile, displayFile);
        }
        BufferedImage thumbnail = toRgb(Thumbnails.of(display).scale(thumbScale).asBufferedImage());
        Path thumbFile = original.resolveSibling(stem + THUMB_SUFFIX);
        writeJpeg(thumbnail, thumbFile, THUMB_QUALITY);
        return new Variants(displayFile, thumbFile);
    }

    //임시 파일에 쓴 뒤 이름을 바꿔서, 앱이 반쯤 쓴 파일을 받는 일이 없게 합니다
    private static void writeJpeg(BufferedImage image, Path target, float quality) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(Files.newOutputStream(tmp))) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.setOutput(out);
            //metadata 를 null 로 넘기므로 EXIF/GPS 등은 저장되지 않습니다
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException | RuntimeException e) {
            deleteQuietly(tmp);
            throw e;
        } finally {
            writer.dispose();
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    //JPEG 는 투명도/팔레트를 저장할 수 없습니다: 투명한 부분은 흰 배경으로 채운 RGB 로 바꿉니다
    static BufferedImage toRgb(BufferedImage image) {
        int type = image.getType();
        if (type == BufferedImage.TYPE_INT_RGB || type == BufferedImage.TYPE_3BYTE_BGR || type == BufferedImage.TYPE_BYTE_GRAY) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.drawImage(image, 0, 0, null);
        } finally {
            g.dispose();
        }
        return rgb;
    }

    static String stemOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    //"/image/5/event/a.jpg" + 파일 a.thumb.jpg → "/image/5/event/a.thumb.jpg"
    static String siblingUrl(String originalUrl, Path variant) {
        return originalUrl.substring(0, originalUrl.lastIndexOf('/') + 1) + variant.getFileName();
    }

    private void deleteIfEmpty(Path dir) {
        if (dir == null || !dir.startsWith(imageService.imageBaseDir()) || dir.equals(imageService.imageBaseDir())) {
            return;
        }
        try (var entries = Files.list(dir)) {
            if (entries.findAny().isEmpty()) {
                Files.deleteIfExists(dir);
            }
        } catch (IOException | SecurityException e) {
            //없거나 비어 있지 않음: 그대로 둡니다
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            log.warn("이미지 파일을 삭제하지 못했습니다: {} ({})", file, e.getMessage());
        }
    }
}
