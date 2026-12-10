package com.social.gatherly.exception;

//ErrorCode 를 가진 예외. GlobalExceptionHandler 가 ErrorResponse.code 로 내려줍니다.
//(코드가 없는 예외는 code 가 null 이며, 앱은 HTTP 상태로 기본 문구를 고릅니다)
public interface CodedError {
    ErrorCode getErrorCode();
}
