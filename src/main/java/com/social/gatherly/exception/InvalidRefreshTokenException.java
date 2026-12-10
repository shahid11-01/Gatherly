package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(INVALID_REFRESH_TOKEN)를 씁니다 (ErrorResponse.code)
@Getter
public class InvalidRefreshTokenException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public InvalidRefreshTokenException(String message) {
        this(ErrorCode.INVALID_REFRESH_TOKEN, message);
    }

    public InvalidRefreshTokenException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public InvalidRefreshTokenException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
