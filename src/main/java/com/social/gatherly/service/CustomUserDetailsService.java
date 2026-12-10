package com.social.gatherly.service;



import com.social.gatherly.entity.Users;
import com.social.gatherly.exception.DuplicateEmailException;
import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UsersRepository usersRepository;
    private final AuthUserCache authUserCache;

    //JWT 필터용: 유저가 아직 있는지와 권한(ROLE)만 필요하므로 짧은 캐시(AuthUserCache)를 거칩니다.
    //비밀번호 해시는 담지 않습니다. 유저가 없으면 UserNotFoundException.
    public UserDetails loadForRequest(String email) {
        UserDetails cached = authUserCache.get(email);
        if (cached != null) {
            return cached;
        }
        UserDetails loaded = loadUserByUsername(email);
        UserDetails principal = new org.springframework.security.core.userdetails.User(
                loaded.getUsername(), "", loaded.getAuthorities());
        authUserCache.put(email, principal);
        return principal;
    }

    //로그인(비밀번호 확인)용: 항상 DB 에서 읽습니다
    @Override
    public UserDetails loadUserByUsername(String email) throws DuplicateEmailException {
        Users user = usersRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("유저가 없습니다."));


        //인증 전용 객체
         return new org.springframework.security.core.userdetails.User(
                 user.getEmail(),
                 user.getPassword(),
                 List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
         );

    }


}
