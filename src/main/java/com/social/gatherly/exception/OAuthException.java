package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(OAUTH_FAILED)를 씁니다 (ErrorResponse.code)
@Getter
public class OAuthException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public OAuthException(String message) {
        this(ErrorCode.OAUTH_FAILED, message);
    }

    public OAuthException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public OAuthException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
