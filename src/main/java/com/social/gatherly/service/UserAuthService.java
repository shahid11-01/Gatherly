package com.social.gatherly.service;


import com.social.gatherly.configuration.JwtTokenProvider;
import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.InvalidRefreshTokenException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserAuthService {
    private final JwtTokenProvider jwtTokenProvider;
    private final UsersRepository usersRepository;


    private String extractToken(String authHeader) {
        if(authHeader != null && authHeader.startsWith("Bearer")) {
            return authHeader.substring(7).trim();
        }
        throw new InvalidRefreshTokenException("토큰이 없습니다");
    }

    public Users getAuthenticatedUser(String autHeader) {
        //토큰/이메일을 로그에 남기지 않습니다
        String token = extractToken(autHeader);
        String userEmail = jwtTokenProvider.getAccessTokenSubject(token);
        if (userEmail == null) {
            throw new InvalidRefreshTokenException("토큰이 유효하지 않습니다");
        }

        return usersRepository.findByEmail(userEmail)
                .orElseThrow(() -> new UserNotFoundException("인증된 유저:" + userEmail + ")를 찾을 수 없습니다"));
    }



}
