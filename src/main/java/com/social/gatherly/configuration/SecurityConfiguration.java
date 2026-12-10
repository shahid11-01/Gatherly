package com.social.gatherly.configuration;

import jakarta.servlet.DispatcherType;


import com.social.gatherly.service.CustomUserDetailsService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

//Spring Security 설정을 위한 Configuration 클래스입니다
@Configuration
//Spring Security의 웹 보안 기능을 활성화합니다
@EnableWebSecurity
@RequiredArgsConstructor
//PreAuthorize, @Secured 등의 메서드 단위 권한 검사를 활성화합니다
@EnableMethodSecurity
public class SecurityConfiguration {
    //로그인한 사용자의 정보를 조회하기 위해
    private final CustomUserDetailsService customUserDetailsService;
    //요청에 포함된 JWT를 검증하고 인증 정보를 처리하는 필터입니다
    private  final JwtAuthenticationFilter jwtAuthenticationFilter;

    //HTTP 요청에 대한 전체적인 인증 및 보안 정책을 설정합니다
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                //REST API 기반의 Stateless 인증을 사용하기 때문에 CSRF 보호를 비활성화합니다.
                .csrf(csrf -> csrf.disable())

                //각 API 요청에 대한 접근 권한을 설정합니다
                .authorizeHttpRequests(authz -> authz
                        //브라우저와 클라이언트 간의 CORS Preflight 요청을 허용합니다.
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // 로그인, 회원가입 및 소셜 로그인 등 인증 없이 접근해야 하는 API를 허용합니다.
                        //(/api/auth/** 전체를 열면 /user/me, /update 등이 토큰 없이 들어와 NPE(500)가 나므로 필요한 것만 허용합니다)
                        .requestMatchers(
                                        "/api/auth/signup",
                                        "/api/auth/signin",
                                        "/api/auth/refresh",
                                        "/api/auth/logout",
                                         "/api/kakao/**",
                                        "/api/google/**",
                                // Swagger API 문서에 접근할 수 있도록 허용합니다.
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html")
                                .permitAll()
                        // 업로드된 이미지 조회(읽기 전용)는 토큰 없이 허용합니다.
                        // 앱의 Image 컴포넌트는 Authorization 헤더를 보낼 수 없으므로 GET/HEAD 만 공개합니다.
                        // (ImageController 가 이미지 폴더 밖의 경로(../)를 막습니다)
                        .requestMatchers(HttpMethod.GET, "/image/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/image/**").permitAll()
                        //관리자 API는 URL 단계에서도 ADMIN 권한을 확인합니다 (컨트롤러 @PreAuthorize 와 이중 확인)
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        //Tomcat 이 내부적으로 넘기는 오류 처리(ERROR dispatch)는 막지 않습니다.
                        //(막으면 끊긴 업로드 같은 오류가 원래 상태 코드 대신 403 으로 바뀝니다. /error 를 직접 호출하는 것은 그대로 인증 필요)
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        //위에서 허용하지 않은 모든 API는 인증된 사용자만 접근할 수 있도록 설정합니다.
                        .anyRequest().authenticated()
                )
                //서버에 세션을 저장하지 않고 JWT를 이용한 Stateless 인증 방식을 사용하기 위해
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                //사용자 인증에 사용할 authenticationProvider를 등록하기 위해
                .authenticationProvider(authenticationProvider())
                //먼저 JWT 인증 필터를 실행하고 그 다음엔 UsernamePasswordAuthenticationFilter
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        //Security Filter Chaing을 Spring Security에 등록하기
        return http.build();

    }
    //Spring Security에서 인증을 처리할 AuthenticationManager를 Bean으로 등록합니다
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        //Spring Security의 기본 Authentication Manager를 가져옵니다.
        return authConfig.getAuthenticationManager();
    }
    //사용자가 입력한 로그인 정보를 실제 사용자 벙보와 비교하여 은증을 처리합니다
    @Bean
    public AuthenticationProvider authenticationProvider() {
        //데이터베이스 기반의 사용자 인증을 처리하는  Provider 를 생성합니다.
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        //사용자 조회에 CustomUserDetailService를 사용하도록 설정하기
        authProvider.setUserDetailsService(customUserDetailsService);
        //비밀번호 비교 시 BCrypt 암호화를 사용하도로 설합니다
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;

    }


    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }


}
