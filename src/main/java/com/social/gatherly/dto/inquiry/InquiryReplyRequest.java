package com.social.gatherly.dto.inquiry;

import com.social.gatherly.Enum.InquiryStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

//관리자 답변 요청 (status 를 보내지 않으면 RESOLVED)
@Getter
@Setter
public class InquiryReplyRequest {
    @NotBlank(message = "답변을 입력해주세요")
    @Size(max = 2000, message = "답변은 2000자 이하여야 합니다")
    private String reply;

    private InquiryStatus status;
}
