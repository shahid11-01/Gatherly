package com.social.gatherly.controller;


import com.social.gatherly.configuration.GlobalConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.Resource;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ImageController {
    private final GlobalConfig globalConfig;

    //확장자 -> Content-Type (Windows 의 Files.probeContentType 은 heic/webp 등에서 null 을 돌려줄 수 있습니다)
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "gif", "image/gif",
            "webp", "image/webp",
            "bmp", "image/bmp",
            "heic", "image/heic",
            "heif", "image/heif"
    );

    @GetMapping("/image/**")
    public ResponseEntity<Resource> getImage(HttpServletRequest request)
        throws IOException {
        String uri = request.getRequestURI().substring(request.getContextPath().length());
        //getRequestURI() 는 디코딩되지 않은 값입니다. 앱(OkHttp)은 공백/한글 파일명을 %20, %ED%95%9C 처럼
        //인코딩해서 요청하므로, 디코딩하지 않으면 디스크의 실제 파일명과 달라 404 가 났습니다.
        String subPath = UriUtils.decode(uri.substring("/image/".length()), StandardCharsets.UTF_8);
        //디코딩 후에도 NUL 이나 역슬래시(Windows 경로 구분자)는 허용하지 않습니다
        if (subPath.indexOf('\0') >= 0 || subPath.indexOf('\\') >= 0) {
            return ResponseEntity.notFound().build();
        }
        Path baseDir = Paths.get(globalConfig.getImageDir()).toAbsolutePath().normalize();
        Path file;
        try {
            file = baseDir.resolve(subPath).normalize();
        } catch (InvalidPathException e) {
            return ResponseEntity.notFound().build();
        }
        //이미지 폴더 밖의 파일은 절대 내려주지 않습니다 (../ 경로 차단, 디코딩 후 검사)
        //이벤트에 아직 연결되지 않은 미리 올린 이미지(staging)도 공개하지 않습니다
        if (!file.startsWith(baseDir) || file.equals(baseDir) || file.startsWith(baseDir.resolve("staging"))
                || !Files.isRegularFile(file)) {
            return ResponseEntity.notFound().build();
        }
        Resource resource = new UrlResource(file.toUri());
        if(!resource.exists() || !resource.isReadable()) {
            return ResponseEntity.notFound().build();
        }
        //파일 이름에 UUID 가 붙어 내용이 바뀌지 않으므로 오래 캐시해도 됩니다 (앱/프록시가 다시 받지 않음).
        //Resource 는 스트리밍으로 내려가며 파일 전체를 메모리에 올리지 않습니다 (Range 요청도 지원).
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentTypeOf(file)))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic().immutable())
                .lastModified(Files.getLastModifiedTime(file).toMillis())
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);

    }

    static String contentTypeOf(Path file) throws IOException {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String byExtension = CONTENT_TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
            if (byExtension != null) {
                return byExtension;
            }
        }
        //허용 목록에 없는 확장자는 브라우저가 실행/표시하지 않도록 다운로드 형식으로만 내려줍니다
        //(예전 업로드에 .html/.svg 같은 파일이 있어도 스크립트로 해석되지 않게)
        return "application/octet-stream";
    }
}
