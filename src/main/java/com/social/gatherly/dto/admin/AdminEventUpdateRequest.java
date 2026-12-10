package com.social.gatherly.dto.admin;

import com.social.gatherly.Enum.EventCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

//관리자 이벤트 수정 요청 (Event 엔티티에 장소 컬럼이 없어 장소는 수정하지 않습니다)
@Getter
@Setter
public class AdminEventUpdateRequest {
    @NotBlank(message = "제목을 입력해주세요")
    @Size(max = 100, message = "제목은 100자 이하여야 합니다")
    private String title;

    @NotBlank(message = "설명을 입력해주세요")
    @Size(max = 5000, message = "설명은 5000자 이하여야 합니다")
    private String description;

    @NotNull(message = "카테고리를 선택해주세요")
    private EventCategory category;

    @NotNull(message = "시작일을 입력해주세요")
    private LocalDateTime startDate;

    @NotNull(message = "종료일을 입력해주세요")
    private LocalDateTime endDate;

    @Min(value = 1, message = "최대 참가자 수는 1명 이상이어야 합니다")
    @Max(value = 10000, message = "최대 참가자 수는 10000명 이하여야 합니다")
    private int maxParticipants;
}
