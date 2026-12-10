package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(ACCESS_DENIED)를 씁니다 (ErrorResponse.code)
@Getter
public class ForbiddenException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public ForbiddenException(String message) {
        this(ErrorCode.ACCESS_DENIED, message);
    }

    public ForbiddenException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public ForbiddenException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
