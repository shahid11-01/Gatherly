package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(INVALID_CREDENTIALS)를 씁니다 (ErrorResponse.code)
@Getter
public class UnauthorizedException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public UnauthorizedException(String message) {
        this(ErrorCode.INVALID_CREDENTIALS, message);
    }

    public UnauthorizedException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public UnauthorizedException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
