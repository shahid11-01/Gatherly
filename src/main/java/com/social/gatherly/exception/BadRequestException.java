package com.social.gatherly.exception;

import lombok.Getter;

//400 Bad Request + 에러 코드.
//IllegalArgumentException 을 상속하므로 기존 핸들러/테스트(IllegalArgumentException)와 그대로 호환됩니다.
@Getter
public class BadRequestException extends IllegalArgumentException implements CodedError {
    private final ErrorCode errorCode;

    public BadRequestException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public BadRequestException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
