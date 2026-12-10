package com.social.gatherly.entity;


import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
//관리자 목록 정렬(최신 가입순)과 대시보드 집계(provider, role, 가입일)용 인덱스
//@BatchSize: 이벤트/문의 목록에서 호스트·작성자를 IN 쿼리 한 번으로 읽습니다
@Table(name = "users", indexes = {
        @Index(name = "idx_users_created_at", columnList = "created_at, user_id"),
        @Index(name = "idx_users_provider", columnList = "provider"),
        @Index(name = "idx_users_role", columnList = "role")
})
@BatchSize(size = 50)
public class Users {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long userId;

    @Column(name = "user_name", columnDefinition = "CHAR(100)", nullable = false, length = 100)
    private String userName;

    @Column(name= "email", columnDefinition = "CHAR(100)", nullable = false, length = 100, unique = true)
    private String email;

    @Column(name = "user_phone", columnDefinition ="CHAR(50)", nullable = true, length = 50)
    private String userPhone;

    @Column(name="password", columnDefinition = "CHAR(255)", nullable = false, length = 255)
    private String password;

    @CreationTimestamp
    @Column(name="created_at", columnDefinition = "DATETIME", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "profile_image_url")
    private String profileImageUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provider provider;

    @Column(name = "provider_id", unique = true, length = 100)
    private String providerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(name="modified_at", columnDefinition="DATETIME", updatable = false)
    private LocalDateTime modifiedAt;

    @OneToMany(mappedBy = "host")
    private List<Event> hostedEvents = new ArrayList<>();

    @OneToMany(mappedBy = "user")
    private List<EventParticipant> participants = new ArrayList<>();






}
