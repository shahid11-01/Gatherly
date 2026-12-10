package com.social.gatherly.dto.inquiry;

import com.social.gatherly.Enum.InquiryStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

//관리자 문의 상태 변경 요청
@Getter
@Setter
public class InquiryStatusRequest {
    @NotNull(message = "상태를 선택해주세요")
    private InquiryStatus status;
}
