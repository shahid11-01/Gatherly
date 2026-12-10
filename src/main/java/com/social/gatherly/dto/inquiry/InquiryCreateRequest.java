package com.social.gatherly.dto.inquiry;

import com.social.gatherly.Enum.InquiryCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

//문의 작성 요청
@Getter
@Setter
public class InquiryCreateRequest {
    @NotNull(message = "문의 종류를 선택해주세요")
    private InquiryCategory category;

    //관련 이벤트 (선택)
    private Long eventId;

    @NotBlank(message = "제목을 입력해주세요")
    @Size(max = 100, message = "제목은 100자 이하여야 합니다")
    private String subject;

    @NotBlank(message = "내용을 입력해주세요")
    @Size(max = 2000, message = "내용은 2000자 이하여야 합니다")
    private String message;
}
