package com.social.gatherly.exception;

import lombok.Getter;

//에러 코드가 없으면 기본 코드(INQUIRY_NOT_FOUND)를 씁니다 (ErrorResponse.code)
@Getter
public class InquiryNotFoundException extends RuntimeException implements CodedError {
    private final ErrorCode errorCode;

    public InquiryNotFoundException(String message) {
        this(ErrorCode.INQUIRY_NOT_FOUND, message);
    }

    public InquiryNotFoundException(ErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public InquiryNotFoundException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
