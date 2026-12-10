package com.social.gatherly.configuration;

import com.social.gatherly.exception.UserNotFoundException;
import com.social.gatherly.service.CustomUserDetailsService;
import io.jsonwebtoken.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    //JWT 생성 및 검증을 담당하는 클래스입니다
    private final JwtTokenProvider jwtTokenProvider;
    //JWT에서 확인하 이메일을 기준으로 사용자 정보를 조회합니다.
    private final CustomUserDetailsService customUserDetailsService;

    //HTTP 요청마다 JWT 인증 수행하는 메서드
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException, java.io.IOException {
        //요청 Header에서 JWT를 가져옵니다.
        String token = getJwtFromRequest(request);
        //JWT가 존재하고 유효한 토큰인지 확인합니다
        //서명/만료를 한 번만 검사하고 이메일(subject)을 꺼냅니다. Refresh Token 은 여기서 받지 않습니다.
        String email = token != null ? jwtTokenProvider.getAccessTokenSubject(token) : null;
        if (email != null) {
            //이메일을 이용해 사용자 정보를 조회합니다 (30초 캐시, 권한 변경/삭제 시 커밋 후 바로 비움).
            //토큰은 유효하지만 유저가 삭제된 경우, 인증 없이 다음 필터로 넘겨 401/403 으로 처리되게 합니다.
            UserDetails userDetails;
            try {
                userDetails = customUserDetailsService.loadForRequest(email);
            } catch (UserNotFoundException e) {
                filterChain.doFilter(request, response);
                return;
            }
            //Spring Security에서 사용할 인증 객체를 생성합니다.
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            userDetails.getAuthorities()
                    );
            //현재 요청에 대한 상세 정보를 인증 객체에 추가합니다.
            authentication.setDetails(
                    new WebAuthenticationDetailsSource().buildDetails(request)
            );
            // 현재 요청을 인증된 사용자로 등록합니다.
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        //JWT 인증 여부와 괸계없이 다음 필터로 요청을 전달합니다.
        filterChain.doFilter(request,response);
    }
    //Authorization Header에서 Bearer 방식의 JWT를 추출합니다.
    private String getJwtFromRequest(HttpServletRequest request) {
        //요청 Header에서 Authorization 값을 가져옵니다.
        String bearerToken = request.getHeader("Authorization");
        // Authorization 값이 Bearer로 시작하는지 확인합니다.
        if(bearerToken != null && bearerToken.startsWith("Bearer ")) {
            //"Bearer" 부분을 게거하고 실제 JWT만 반환합니다
            return bearerToken.substring(7);
        }
        return null;
    }

}
