package com.social.gatherly.service;


import com.social.gatherly.configuration.GlobalConfig;
import com.social.gatherly.configuration.PerfLog;
import com.social.gatherly.Enum.ImageType;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.repository.EventImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImageService {
    private final GlobalConfig globalConfig;

    private final EventImageRepository eventImageRepository;

    static {
        //헤더만 읽는 검사에 디스크 캐시 파일을 만들지 않도록 (ImageIO 기본값은 임시 파일 캐시)
        ImageIO.setUseCache(false);
    }

    //한 번에 올릴 수 있는 이벤트 이미지 수 (요청 크기 제한 50MB 와 함께 디스크/메모리 사용을 묶어 둡니다)
    public static final int MAX_IMAGES_PER_UPLOAD = 10;

    //이벤트를 만들기 전에 미리 올려 둔 이미지 (유저별 최대 개수, 보관 시간)
    static final String STAGING_DIR = "staging";
    static final int MAX_STAGED_PER_USER = 30;
    static final Duration STAGED_TTL = Duration.ofHours(24);
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    //저장을 허용하는 확장자. ImageController 는 이 확장자만 이미지 Content-Type 으로 내려줍니다.
    //(Content-Type 은 클라이언트가 정하는 값이라 "image/png" 로 보낸 .html 파일이 저장되는 것을 막기 위해)
    static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif");

    //---- 검사 ----

    //파일 내용(매직 넘버 + ImageIO 헤더)으로 실제 이미지인지 확인합니다. 헤더 몇 KB 만 읽습니다.
    //이미지가 아님 → INVALID_IMAGE_TYPE, HEIC 처럼 읽을 수 없는 형식 → UNSUPPORTED_IMAGE_FORMAT
    ImageFormat inspect(MultipartFile image) throws IOException {
        if (image == null || image.isEmpty()) {
            throw new BadRequestException(ErrorCode.INVALID_IMAGE_TYPE);
        }
        byte[] header;
        try (InputStream in = image.getInputStream()) {
            header = in.readNBytes(ImageFormat.HEADER_BYTES);
        }
        ImageFormat format = ImageFormat.detect(header);
        if (format == ImageFormat.UNKNOWN) {
            throw new BadRequestException(ErrorCode.INVALID_IMAGE_TYPE);
        }
        if (!format.isReadable()) {
            throw new BadRequestException(ErrorCode.UNSUPPORTED_IMAGE_FORMAT);
        }
        try (InputStream in = image.getInputStream()) {
            if (readDimensions(in) == null) {
                //매직 넘버는 맞지만 헤더가 깨진 파일
                throw new BadRequestException(ErrorCode.INVALID_IMAGE_TYPE);
            }
        }
        return format;
    }

    //{width, height} 또는 읽을 수 없으면 null (헤더만 읽음)
    static int[] readDimensions(InputStream in) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void inspectAll(List<MultipartFile> images, List<ImageFormat> formats) throws IOException {
        if (images == null || images.isEmpty()) {
            throw new BadRequestException(ErrorCode.NO_IMAGES);
        }
        if (images.size() > MAX_IMAGES_PER_UPLOAD) {
            throw new BadRequestException(ErrorCode.TOO_MANY_IMAGES);
        }
        for (MultipartFile image : images) {
            formats.add(inspect(image));
        }
    }

    //업로드 임시 파일을 target 으로 옮깁니다 (같은 드라이브면 이름 변경, 아니면 스트림 복사. 파일 전체를 메모리에 올리지 않음)
    private static void save(MultipartFile image, Path target) throws IOException {
        long start = System.nanoTime();
        //transferTo(File) 은 Tomcat 이 임시 파일을 이름만 바꿔 옮깁니다 (transferTo(Path) 의 기본 구현은 스트림 복사)
        image.transferTo(target.toFile());
        if (PerfLog.enabled()) {
            PerfLog.LOG.debug("file save {} ({} bytes) in {} ms", target.getFileName(), image.getSize(), PerfLog.msSince(start));
        }
    }

    //---- 이벤트 이미지 바로 저장 (기존 POST /api/event/{eventId}/images) ----

    //이벤트 이미지 파일 저장 후 "/image/{eventId}/event/{파일}" 경로 목록을 돌려줍니다.
    //DB 트랜잭션 밖에서 호출합니다 (파일 쓰는 동안 DB 커넥션을 잡지 않도록).
    //중간에 실패하면 이미 저장한 파일을 지우고 예외를 던집니다.
    public List<String> eventImageUpload(Long eventId, List<MultipartFile> eventImages, ImageType type) throws IOException {
        List<ImageFormat> formats = new ArrayList<>();
        inspectAll(eventImages, formats);

        Path dir = Paths.get(globalConfig.getImageDir(), String.valueOf(eventId), type.getType());
        Files.createDirectories(dir);
        List<String> filePathList = new ArrayList<>();
        try {
            for (int i = 0; i < eventImages.size(); i++) {
                MultipartFile image = eventImages.get(i);
                //이름 중복 방지 + 확장자는 실제 내용에 맞춤 (예: 내용이 JPEG 인 .heic → .jpg)
                String savedName = UUID.randomUUID() + "_" + withExtension(safeFileName(image.getOriginalFilename()), formats.get(i));
                save(image, dir.resolve(savedName));
                filePathList.add("/image/" + eventId + "/" + type.getType() + "/" + savedName);
            }
        } catch (IOException | RuntimeException e) {
            filePathList.forEach(this::deleteStoredImage);
            throw e;
        }
        return filePathList;
    }

    public String uploadUserImage(Users user, MultipartFile image) throws IOException {
        ImageFormat format = inspect(image);
        Path dir = Paths.get(globalConfig.getImageDir(), "user", String.valueOf(user.getUserId()));
        Files.createDirectories(dir);
        String savedName = UUID.randomUUID() + "_" + withExtension(safeFileName(image.getOriginalFilename()), format);
        save(image, dir.resolve(savedName));
        return "/image/user/" + user.getUserId() + "/" + savedName;
    }

    //---- 미리 올리기 (POST /api/event/staged-images → 이벤트 생성 시 token 으로 연결) ----
    //사진은 유저가 폼을 채우는 동안 한 장씩 올라가고, 이벤트 생성 요청은 token 만 보냅니다.
    //이벤트 행과 이미지 행은 한 트랜잭션에서 함께 만들어지므로 사진 일부만 있는 이벤트가 생기지 않습니다.
    //연결되지 않은 파일은 STAGED_TTL 후 cleanupStaging() 이 지웁니다.

    private Path stagingDir(Long userId) {
        return imageBaseDir().resolve(STAGING_DIR).resolve(String.valueOf(userId));
    }

    public List<String> stageImages(Long userId, List<MultipartFile> images) throws IOException {
        List<ImageFormat> formats = new ArrayList<>();
        inspectAll(images, formats);

        Path dir = Files.createDirectories(stagingDir(userId));
        if (countFiles(dir) + images.size() > MAX_STAGED_PER_USER) {
            throw new BadRequestException(ErrorCode.TOO_MANY_IMAGES);
        }
        List<String> tokens = new ArrayList<>();
        List<Path> saved = new ArrayList<>();
        try {
            for (int i = 0; i < images.size(); i++) {
                String token = UUID.randomUUID().toString();
                Path target = dir.resolve(token + "." + formats.get(i).getExtension());
                save(images.get(i), target);
                saved.add(target);
                tokens.add(token);
            }
        } catch (IOException | RuntimeException e) {
            saved.forEach(ImageService::deleteQuietly);
            throw e;
        }
        return tokens;
    }

    //token 이 가리키는 미리 올린 파일들을 이벤트 폴더로 옮기고 "/image/{eventId}/event/{파일}" 목록을 돌려줍니다.
    //하나라도 없으면(만료, 다른 유저의 token, 잘못된 형식) 아무것도 옮기지 않고 STAGED_IMAGE_NOT_FOUND.
    //이벤트 생성 트랜잭션 안에서 호출합니다 (같은 드라이브 안의 이름 변경이라 빠릅니다).
    public List<String> claimStagedImages(Long userId, List<String> tokens, Long eventId) throws IOException {
        if (tokens.size() > MAX_IMAGES_PER_UPLOAD) {
            throw new BadRequestException(ErrorCode.TOO_MANY_IMAGES);
        }
        if (new HashSet<>(tokens).size() != tokens.size()) {
            throw new BadRequestException(ErrorCode.STAGED_IMAGE_NOT_FOUND);
        }
        Path dir = stagingDir(userId);
        List<Path> sources = new ArrayList<>();
        for (String token : tokens) {
            Path source = token == null ? null : findStaged(dir, token);
            if (source == null) {
                throw new BadRequestException(ErrorCode.STAGED_IMAGE_NOT_FOUND);
            }
            sources.add(source);
        }

        Path eventDir = Files.createDirectories(imageBaseDir().resolve(String.valueOf(eventId)).resolve(ImageType.EVENT.getType()));
        List<String> urls = new ArrayList<>();
        try {
            for (Path source : sources) {
                String name = source.getFileName().toString();
                Files.move(source, eventDir.resolve(name));
                urls.add("/image/" + eventId + "/" + ImageType.EVENT.getType() + "/" + name);
            }
        } catch (IOException | RuntimeException e) {
            returnToStaging(userId, urls);
            throw e;
        }
        return urls;
    }

    //이벤트 생성 트랜잭션이 롤백되면 옮긴 파일을 다시 staging 으로 돌려 놓습니다 (앱이 같은 token 으로 다시 시도할 수 있게)
    public void returnToStaging(Long userId, List<String> urls) {
        Path dir = stagingDir(userId);
        for (String url : urls) {
            Path file = resolveStoredImage(url);
            if (file == null) {
                continue;
            }
            try {
                Files.createDirectories(dir);
                Files.move(file, dir.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | SecurityException e) {
                log.warn("미리 올린 이미지를 되돌리지 못했습니다: {} ({})", file, e.getMessage());
                deleteQuietly(file);
            }
        }
    }

    private static Path findStaged(Path dir, String token) {
        if (!TOKEN.matcher(token).matches()) {
            return null;
        }
        for (ImageFormat format : ImageFormat.values()) {
            if (format.isReadable()) {
                Path candidate = dir.resolve(token + "." + format.getExtension());
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static long countFiles(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.count();
        }
    }

    //1시간마다 STAGED_TTL 보다 오래된 미리 올린 파일 삭제 (폼을 채우다 그만둔 경우 등)
    @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT1H")
    public void cleanupStaging() {
        cleanupStaging(Instant.now().minus(STAGED_TTL));
    }

    int cleanupStaging(Instant olderThan) {
        Path root = imageBaseDir().resolve(STAGING_DIR);
        if (!Files.isDirectory(root)) {
            return 0;
        }
        int deleted = 0;
        try (DirectoryStream<Path> users = Files.newDirectoryStream(root)) {
            for (Path userDir : users) {
                if (!Files.isDirectory(userDir)) {
                    continue;
                }
                try (DirectoryStream<Path> files = Files.newDirectoryStream(userDir)) {
                    for (Path file : files) {
                        if (Files.getLastModifiedTime(file).toInstant().isBefore(olderThan) && deleteQuietly(file)) {
                            deleted++;
                        }
                    }
                }
            }
        } catch (IOException | SecurityException e) {
            log.warn("미리 올린 이미지 정리 실패: {}", e.getMessage());
        }
        if (deleted > 0) {
            log.info("만료된 미리 올린 이미지 {}개를 삭제했습니다", deleted);
        }
        return deleted;
    }

    //---- 파일 이름 ----

    static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    //확장자를 실제 형식의 것으로 바꿉니다 ("IMG_1.heic" + JPEG → "IMG_1.jpg")
    static String withExtension(String safeName, ImageFormat format) {
        int dot = safeName.lastIndexOf('.');
        String stem = dot > 0 ? safeName.substring(0, dot) : safeName;
        return stem + "." + format.getExtension();
    }

    //클라이언트가 보낸 파일 이름에서 경로(../, \ 등)를 제거하고 안전한 문자만 남깁니다.
    //("../../x.png" 같은 이름으로 이미지 폴더 밖에 파일이 저장되는 것을 막기 위해)
    static String safeFileName(String originalFileName) {
        if (originalFileName == null) {
            return "image";
        }
        String name = originalFileName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        //"..", "." 처럼 점만 있는 이름도 막습니다
        if (name.isBlank() || name.chars().allMatch(c -> c == '.')) {
            return "image";
        }
        return name;
    }


    //---- 파일 삭제 (DB 커밋 후 ResourceCleanupListener 에서만 호출) ----
    //파일이 없거나 지우지 못해도 예외를 던지지 않습니다 (삭제 자체는 이미 커밋됨)

    Path imageBaseDir() {
        return Paths.get(globalConfig.getImageDir()).toAbsolutePath().normalize();
    }

    //DB 에 저장된 "/image/..." 경로를 이미지 폴더 안의 실제 파일 경로로 바꿉니다.
    //이미지 폴더 밖을 가리키면(../ 등) null 을 돌려줍니다. (ImageController 와 같은 규칙)
    public Path resolveStoredImage(String imageUrl) {
        if (imageUrl == null) {
            return null;
        }
        String value = imageUrl.trim().replace('\\', '/');
        if (!value.startsWith("/image/")) {
            return null;
        }
        Path baseDir = imageBaseDir();
        Path file = baseDir.resolve(value.substring("/image/".length())).normalize();
        if (!file.startsWith(baseDir) || file.equals(baseDir)) {
            return null;
        }
        return file;
    }

    public boolean deleteStoredImage(String imageUrl) {
        Path file = resolveStoredImage(imageUrl);
        if (file == null) {
            return false;
        }
        return deleteQuietly(file);
    }

    private static boolean deleteQuietly(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            log.warn("이미지 파일을 삭제하지 못했습니다: {} ({})", file, e.getMessage());
            return false;
        }
    }

    //이벤트 이미지 폴더 전체: {imageDir}/{eventId}
    public void deleteEventImageDirectory(Long eventId) {
        if (eventId != null) {
            deleteDirectoryTree(imageBaseDir().resolve(String.valueOf(eventId)));
        }
    }

    //유저 프로필 이미지 폴더 전체 (이전 프로필 사진 포함): {imageDir}/user/{userId}
    //미리 올려 두고 이벤트에 연결하지 않은 이미지도 함께 지웁니다: {imageDir}/staging/{userId}
    public void deleteUserImageDirectory(Long userId) {
        if (userId != null) {
            deleteDirectoryTree(imageBaseDir().resolve("user").resolve(String.valueOf(userId)));
            deleteDirectoryTree(stagingDir(userId));
        }
    }

    private void deleteDirectoryTree(Path dir) {
        Path baseDir = imageBaseDir();
        Path target = dir.toAbsolutePath().normalize();
        //이미지 폴더 자체나 user/staging 폴더 전체, 폴더 밖은 절대 지우지 않습니다
        if (!target.startsWith(baseDir) || target.equals(baseDir) || target.equals(baseDir.resolve("user"))
                || target.equals(baseDir.resolve(STAGING_DIR))) {
            return;
        }
        if (!Files.isDirectory(target)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(target)) {
            paths.sorted(Comparator.reverseOrder())
                    .filter(path -> path.startsWith(target))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException | SecurityException e) {
                            log.warn("이미지 파일/폴더를 삭제하지 못했습니다: {} ({})", path, e.getMessage());
                        }
                    });
        } catch (IOException | SecurityException e) {
            log.warn("이미지 폴더를 읽지 못했습니다: {} ({})", target, e.getMessage());
        }
    }

}
