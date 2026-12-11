package com.social.gatherly.repository;

import com.social.gatherly.Enum.Provider;
import com.social.gatherly.Enum.Role;
import com.social.gatherly.entity.Users;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UsersRepository extends JpaRepository<Users, Long> {
    Optional<Users> findByEmail(String email);

    //이미지 미리 올리기처럼 id 만 필요한 경우 (엔티티 전체를 읽지 않음)
    @Query("SELECT u.userId FROM Users u WHERE u.email = :email")
    Optional<Long> findUserIdByEmail(@Param("email") String email);


    boolean existsByEmail(String email);

    //관리자 대시보드 - provider별 유저 수
    long countByProvider(Provider provider);

    //관리자 대시보드 - 특정 시간 이후 가입한 유저 수
    long countByCreatedAtAfter(LocalDateTime dateTime);

    //관리자 유저 목록 - provider 필터 + 이름/이메일 검색
    @Query(
            value = "SELECT u FROM Users u WHERE u.provider IN :providers " +
                    "AND (LOWER(u.userName) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
                    "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%')))",
            countQuery = "SELECT COUNT(u) FROM Users u WHERE u.provider IN :providers " +
                    "AND (LOWER(u.userName) LIKE LOWER(CONCAT('%', :keyword, '%')) " +
                    "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :keyword, '%')))"
    )
    Page<Users> searchByProviders(@Param("providers") Collection<Provider> providers,
                                  @Param("keyword") String keyword,
                                  Pageable pageable);

    //마지막 관리자 보호
    long countByRole(Role role);

    //관리자 대시보드 - 최근 가입 유저
    List<Users> findTop5ByOrderByCreatedAtDescUserIdDesc();

    //대소문자만 다른 이메일도 중복으로 봅니다 (MySQL 기본 collation 과 같은 기준)
    boolean existsByEmailIgnoreCaseAndUserIdNot(String email, Long userId);

    //프로필 이미지 경로만 변경 (파일 저장은 트랜잭션 밖에서 끝난 뒤)
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Users u SET u.profileImageUrl = :url WHERE u.userId = :userId")
    int updateProfileImageUrl(@Param("userId") Long userId, @Param("url") String url);

    //유저 삭제 (자식 데이터를 먼저 지운 뒤 마지막에 호출)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Users u WHERE u.userId = :userId")
    int deleteByIdBulk(@Param("userId") Long userId);
}
