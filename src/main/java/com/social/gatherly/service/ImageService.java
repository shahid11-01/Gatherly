package com.social.gatherly.service;


import com.social.gatherly.configuration.GlobalConfig;
import com.social.gatherly.Enum.ImageType;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.repository.EventImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImageService {
    private final GlobalConfig globalConfig;

    private final EventImageRepository eventImageRepository;

    //한 번에 올릴 수 있는 이벤트 이미지 수 (요청 크기 제한 50MB 와 함께 디스크/메모리 사용을 묶어 둡니다)
    public static final int MAX_IMAGES_PER_UPLOAD = 10;

    //저장을 허용하는 확장자. ImageController 는 이 확장자만 이미지 Content-Type 으로 내려줍니다.
    //(Content-Type 은 클라이언트가 정하는 값이라 "image/png" 로 보낸 .html 파일이 저장되는 것을 막기 위해)
    static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif");

    //이벤트 이미지 파일 저장 후 "/image/{eventId}/event/{파일}" 경로 목록을 돌려줍니다.
    //DB 트랜잭션 밖에서 호출합니다 (파일 쓰는 동안 DB 커넥션을 잡지 않도록).
    //중간에 실패하면 이미 저장한 파일을 지우고 예외를 던집니다.
    public List<String> eventImageUpload(Long eventId, List<MultipartFile> eventImages, ImageType type) throws IOException {
        if (eventImages == null || eventImages.isEmpty()) {
            throw new BadRequestException(ErrorCode.NO_IMAGES);
        }
        if (eventImages.size() > MAX_IMAGES_PER_UPLOAD) {
            throw new BadRequestException(ErrorCode.TOO_MANY_IMAGES);
        }
        for (MultipartFile image : eventImages) {
            validateImage(image);
        }

        Path dir = Paths.get(globalConfig.getImageDir(), String.valueOf(eventId), type.getType());
        Files.createDirectories(dir);
        List<String> filePathList = new ArrayList<>();
        try {
            for (MultipartFile image : eventImages) {
                //이름 중복 방지
                String savedName = UUID.randomUUID() + "_" + safeFileName(image.getOriginalFilename());
                //transferTo 는 업로드 임시 파일을 옮기거나 스트림으로 복사합니다 (파일 전체를 메모리에 올리지 않음)
                image.transferTo(dir.resolve(savedName).toFile());
                filePathList.add("/image/" + eventId + "/" + type.getType() + "/" + savedName);
            }
        } catch (IOException | RuntimeException e) {
            filePathList.forEach(this::deleteStoredImage);
            throw e;
        }
        return filePathList;
    }

    public String uploadUserImage(Users user, MultipartFile image) throws IOException {
        validateImage(image);
        Path dir = Paths.get(globalConfig.getImageDir(), "user", String.valueOf(user.getUserId()));
        Files.createDirectories(dir);
        String savedName = UUID.randomUUID() + "_" + safeFileName(image.getOriginalFilename());
        image.transferTo(dir.resolve(savedName).toFile());
        return "/image/user/" + user.getUserId() + "/" + savedName;
    }

    private static void validateImage(MultipartFile image) {
        if (image == null || image.isEmpty()
                || image.getContentType() == null || !image.getContentType().startsWith("image/")
                || !ALLOWED_EXTENSIONS.contains(extensionOf(safeFileName(image.getOriginalFilename())))) {
            throw new BadRequestException(ErrorCode.INVALID_IMAGE_TYPE);
        }
    }

    static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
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

    private Path imageBaseDir() {
        return Paths.get(globalConfig.getImageDir()).toAbsolutePath().normalize();
    }

    //DB 에 저장된 "/image/..." 경로를 이미지 폴더 안의 실제 파일 경로로 바꿉니다.
    //이미지 폴더 밖을 가리키면(../ 등) null 을 돌려줍니다. (ImageController 와 같은 규칙)
    Path resolveStoredImage(String imageUrl) {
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
    public void deleteUserImageDirectory(Long userId) {
        if (userId != null) {
            deleteDirectoryTree(imageBaseDir().resolve("user").resolve(String.valueOf(userId)));
        }
    }

    private void deleteDirectoryTree(Path dir) {
        Path baseDir = imageBaseDir();
        Path target = dir.toAbsolutePath().normalize();
        //이미지 폴더 자체나 user 폴더 전체, 폴더 밖은 절대 지우지 않습니다
        if (!target.startsWith(baseDir) || target.equals(baseDir) || target.equals(baseDir.resolve("user"))) {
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
