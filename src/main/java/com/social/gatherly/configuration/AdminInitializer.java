package com.social.gatherly.configuration;

import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Users;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

//서버 시작 시 관리자 계정을 준비합니다.
//회원가입은 항상 Role.USER 로 저장되기 때문에, 관리자는 application.properties 로만 만들 수 있습니다.
//  admin.email=...      (없으면 아무것도 하지 않습니다)
//  admin.password=...   (새 계정을 만들 때만 사용)
//  admin.name=...       (선택, 기본값 Admin)
//이미 같은 이메일의 유저가 있으면 비밀번호는 그대로 두고 role 만 ADMIN 으로 변경합니다.
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

    private final UsersRepository usersRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${admin.email:}")
    private String adminEmail;

    @Value("${admin.password:}")
    private String adminPassword;

    @Value("${admin.name:Admin}")
    private String adminName;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (adminEmail == null || adminEmail.isBlank()) {
            return;
        }
        String email = adminEmail.trim();

        usersRepository.findByEmail(email).ifPresentOrElse(user -> {
            if (user.getRole() != Role.ADMIN) {
                user.setRole(Role.ADMIN);
                user.setModifiedAt(LocalDateTime.now());
                log.info("기존 유저를 관리자로 변경했습니다: {}", email);
            }
        }, () -> {
            if (adminPassword == null || adminPassword.isBlank()) {
                log.warn("admin.password 가 없어 관리자 계정을 만들지 않았습니다: {}", email);
                return;
            }
            Users admin = new Users();
            admin.setUserName(adminName);
            admin.setEmail(email);
            admin.setPassword(passwordEncoder.encode(adminPassword));
            admin.setProvider(Provider.LOCAL);
            admin.setRole(Role.ADMIN);
            admin.setCreatedAt(LocalDateTime.now());
            admin.setModifiedAt(LocalDateTime.now());
            usersRepository.save(admin);
            log.info("관리자 계정을 생성했습니다: {}", email);
        });
    }
}
