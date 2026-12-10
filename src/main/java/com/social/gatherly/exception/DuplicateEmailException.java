package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(EMAIL_ALREADY_EXISTS)를 씁니다 (ErrorResponse.code)
@Getter
public class DuplicateEmailException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public DuplicateEmailException(String message) {
        this(ErrorCode.EMAIL_ALREADY_EXISTS, message);
    }

    public DuplicateEmailException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public DuplicateEmailException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
