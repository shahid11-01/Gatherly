package com.social.gatherly.service;


import com.social.gatherly.configuration.PublicUrlResolver;
import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.dto.*;
import com.social.gatherly.entity.Users;
import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.exception.BadRequestException;
import com.social.gatherly.exception.DuplicateEmailException;
import com.social.gatherly.exception.ErrorCode;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.UsersRepository;
import io.jsonwebtoken.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UsersRepository usersRepository;

    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserAuthService userAuthService;
    private final RefreshTokenService refreshTokenService;
    private final TokenService tokenService;
    private final ImageService imageService;
    private final PublicUrlResolver publicUrlResolver;
    private final AuthUserCache authUserCache;

    public void signUp(SignUpRequestDto signUpRequestDto) {
        if( usersRepository.findByEmail(signUpRequestDto.getEmail()).isPresent()) {
            throw new DuplicateEmailException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        Users user = new Users();
        user.setUserName(signUpRequestDto.getUserName());
        user.setEmail(signUpRequestDto.getEmail());
        user.setUserPhone(signUpRequestDto.getUserPhone());
        user.setPassword(passwordEncoder.encode(signUpRequestDto.getPassword()));
        user.setProvider(Provider.LOCAL);
        user.setRole(Role.USER);
        user.setCreatedAt(LocalDateTime.now());
        user.setModifiedAt(LocalDateTime.now());
        try {
            //동시에 같은 이메일로 가입하면 위 확인을 둘 다 통과할 수 있습니다.
            //users.email 유니크 제약이 하나만 남기고, 나머지는 500/DATA_CONFLICT 대신 EMAIL_ALREADY_EXISTS 로 응답합니다.
            usersRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateEmailException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
    }

    //프로필 수정
    //- 이름/전화번호: 로컬, 소셜(Google/Kakao) 모두 수정 가능
    //  (이전에는 값을 바꾼 뒤 소셜 계정이면 예외를 던져 트랜잭션이 롤백되었고 500 이 났습니다)
    //- 이메일: 로컬 계정만 변경 가능. 소셜 계정은 같은 값(또는 생략)만 허용합니다.
    //- 이메일이 바뀌면 JWT subject(이메일)도 바뀌어야 하므로 새 토큰을 발급하고 이전 Refresh Token 은 지웁니다.
    @Transactional
    public UpdateUserResponse updateUser(UpdateUserRequest updateUserRequest, String email) {
        Users user = usersRepository.findByEmail(email).orElseThrow(()
                -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));

        String userName = updateUserRequest.getUserName() != null ? updateUserRequest.getUserName().trim() : "";
        if (userName.isEmpty()) {
            throw new BadRequestException(ErrorCode.NAME_REQUIRED);
        }
        String phone = updateUserRequest.getUserPhone() != null ? updateUserRequest.getUserPhone().trim() : null;

        String requestedEmail = updateUserRequest.getEmail() != null ? updateUserRequest.getEmail().trim() : "";
        boolean emailChanged = !requestedEmail.isEmpty() && !user.getEmail().equalsIgnoreCase(requestedEmail);
        if (emailChanged) {
            if (!user.getProvider().equals(Provider.LOCAL)) {
                throw new BadRequestException(ErrorCode.SOCIAL_EMAIL_IMMUTABLE);
            }
            if (usersRepository.existsByEmail(requestedEmail)) {
                throw new DuplicateEmailException(ErrorCode.EMAIL_ALREADY_EXISTS);
            }
        }

        user.setUserName(userName);
        user.setUserPhone(phone == null || phone.isEmpty() ? null : phone);
        if (emailChanged) {
            user.setEmail(requestedEmail);
        }
        //유니크 제약 위반 등은 토큰을 만들기 전에 여기서 드러나게 합니다
        usersRepository.saveAndFlush(user);

        UserResponseDto dto = UserResponseDto.from(user, publicUrlResolver.baseUrl());
        if (!emailChanged) {
            return new UpdateUserResponse(dto, null, null);
        }
        refreshTokenService.deleteRefreshToken(email);
        authUserCache.evictAfterCommit(email);
        AuthResponseDto tokens = tokenService.generateTokens(user.getEmail(), "Email changed");
        return new UpdateUserResponse(dto, tokens.getAccessToken(), tokens.getRefreshToken());
    }

    //비밀번호를 체크하고 + 바꾸기
    //토큰은 무효화하지 않습니다 (JWT subject 는 이메일이라 비밀번호 변경 후에도 현재 세션이 유지됩니다)
    @Transactional
    public void changePassword(ChangePasswordRequest request, String email) {
        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));

        if(!user.getProvider().equals(Provider.LOCAL)) {
            throw new BadRequestException(ErrorCode.LOCAL_ACCOUNT_ONLY);
        }
        if (request.getCurrentPassword() == null || request.getNewPassword() == null
                || request.getNewPassword().isBlank()) {
            throw new BadRequestException(ErrorCode.PASSWORD_REQUIRED);
        }

        if(!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new BadRequestException(ErrorCode.WRONG_CURRENT_PASSWORD);
        }
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        usersRepository.save(user);
    }

    // 비밀번호가 맞는지 체크
    public String confirmPassword(UserPasswordVerifyRequest request, String email ) {
        if(request == null || request.getPassword() == null) {
            throw new BadRequestException(ErrorCode.PASSWORD_REQUIRED);
        }

        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));

        if(!user.getProvider().equals(Provider.LOCAL)) {
            throw new BadRequestException(ErrorCode.LOCAL_ACCOUNT_ONLY);
        }

        if (passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            return "인증에 성공하였습니다";
        } else{
            throw new BadRequestException(ErrorCode.PASSWORD_MISMATCH);

        }

    }
    //현재 로그인한 사용자 조회
    public UserResponseDto getCurrentUser(String email) {
        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() ->
                        new UserNotFoundException(ErrorCode.USER_NOT_FOUND));
        return UserResponseDto.from( user, publicUrlResolver.baseUrl());
    }


    public AuthResponseDto loginUser(LoginRequestDto loginRequestDto) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        loginRequestDto.getEmail(),
                        loginRequestDto.getPassword()
                )
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);


        return tokenService.generateTokens(
                authentication.getName(),
                "Login successful"
        );
    }

    //트랜잭션 없이 실행합니다: 파일을 쓰는 동안 DB 커넥션을 잡지 않도록 (조회와 저장은 각각 짧은 트랜잭션)
    public String updateProfileImage(String email, MultipartFile image) throws IOException, java.io.IOException {
        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException(ErrorCode.USER_NOT_FOUND));
        String url = imageService.uploadUserImage(user, image);
        //이 컬럼만 바꿉니다 (분리된 엔티티를 save 하면 그 사이 바뀐 이름/전화번호를 덮어쓸 수 있음)
        if (usersRepository.updateProfileImageUrl(user.getUserId(), url) == 0) {
            imageService.deleteStoredImage(url);
            throw new UserNotFoundException(ErrorCode.USER_NOT_FOUND);
        }
        //클라이언트가 바로 표시할 수 있는 URL을 돌려줍니다 (UserResponseDto 와 같은 형식: domain + /image/...).
        //이전에는 imageDir(서버의 로컬 폴더 경로, 예: C:\Gatherly)을 붙여서 앱에서 이미지를 불러올 수 없었습니다.
        return publicUrlResolver.toAbsolute(url);
    }
}
