package com.social.gatherly.dto;


import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;

//{ status, message, timestamp, code }
//code 는 앱이 번역 문구를 고르기 위한 안정적인 에러 코드입니다 (ErrorCode 이름, 없으면 null).
//기존 필드(status, message, timestamp)는 그대로 유지됩니다.
@Getter
@AllArgsConstructor
public class ErrorResponse {
    private int status;

    private String message;

    private LocalDateTime timestamp;

    private String code;

    public ErrorResponse(int status, String message, LocalDateTime timestamp) {
        this(status, message, timestamp, null);
    }

}
