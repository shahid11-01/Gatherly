package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(EVENT_NOT_FOUND)를 씁니다 (ErrorResponse.code)
@Getter
public class EventNotFoundException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public EventNotFoundException(String message) {
        this(ErrorCode.EVENT_NOT_FOUND, message);
    }

    public EventNotFoundException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public EventNotFoundException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
