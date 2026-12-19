package com.social.gatherly.support;

import com.social.gatherly.service.RefreshTokenService;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

//삭제/문의 통합 테스트 공통 설정
//- 인메모리 H2 DB (실제 MySQL 데이터는 절대 건드리지 않습니다)
//- 이미지 폴더는 임시 폴더 (JVM 종료 시 삭제)
//- Redis 대신 RefreshTokenService 를 mock 으로 대체
//- AdminInitializer 는 admin.email 을 비워 비활성화
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:gatherly_test;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "admin.email=",
        //로그인 요청 제한은 LoginRateLimitApiTest 에서만 켭니다 (다른 테스트는 같은 IP 로 여러 번 로그인함)
        "rate-limit.enabled=false",
        "global.var.domain=http://test-host"
})
@Import(TestData.class)
public abstract class H2IntegrationTest {

    protected static final Path IMAGE_DIR = createImageDir();

    @MockitoBean
    protected RefreshTokenService refreshTokenService;

    private static Path createImageDir() {
        try {
            Path dir = Files.createTempDirectory("gatherly-test-images");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteTree(dir)));
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deleteTree(Path dir) {
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            //임시 폴더라 실패해도 무시
        }
    }

    @DynamicPropertySource
    static void imageDir(DynamicPropertyRegistry registry) {
        registry.add("global.var.image-dir", () -> IMAGE_DIR.toString());
    }
}
