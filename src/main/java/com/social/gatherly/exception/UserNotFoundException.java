package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(USER_NOT_FOUND)를 씁니다 (ErrorResponse.code)
@Getter
public class UserNotFoundException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public UserNotFoundException(String message) {
        this(ErrorCode.USER_NOT_FOUND, message);
    }

    public UserNotFoundException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public UserNotFoundException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
