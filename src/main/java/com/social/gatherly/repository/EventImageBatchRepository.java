package com.social.gatherly.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

//이벤트 이미지 행을 INSERT 한 번으로 저장합니다.
//(IDENTITY 키를 쓰는 엔티티는 Hibernate 가 JDBC 배치를 하지 않아 saveAll 이 이미지마다 INSERT 를 보냅니다)
//호출하는 쪽의 트랜잭션에 참여합니다 (JpaTransactionManager 가 같은 커넥션을 JdbcTemplate 에 넘겨줌).
@Repository
@RequiredArgsConstructor
public class EventImageBatchRepository {

    private final JdbcTemplate jdbcTemplate;

    public int insertAll(Long eventId, List<String> imageUrls) {
        if (imageUrls.isEmpty()) {
            return 0;
        }
        String sql = "INSERT INTO event_image (event_id, event_image_url) VALUES "
                + String.join(", ", Collections.nCopies(imageUrls.size(), "(?, ?)"));
        List<Object> args = new ArrayList<>(imageUrls.size() * 2);
        for (String url : imageUrls) {
            args.add(eventId);
            args.add(url);
        }
        return jdbcTemplate.update(sql, args.toArray());
    }
}
