package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(DATA_CONFLICT)를 씁니다 (ErrorResponse.code)
@Getter
public class ConflictException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public ConflictException(String message) {
        this(ErrorCode.DATA_CONFLICT, message);
    }

    public ConflictException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public ConflictException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
