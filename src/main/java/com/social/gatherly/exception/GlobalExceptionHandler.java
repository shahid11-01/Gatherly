package com.social.gatherly.exception;


import com.social.gatherly.dto.ErrorResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;

//모든 에러 응답 형식: { status, message, timestamp, code }
//code(ErrorCode 이름)는 앱이 현재 언어로 문구를 보여주기 위한 값입니다. message 는 기존과 같은 기본 문구입니다.
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String message, ErrorCode code) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(status.value(), message, LocalDateTime.now(),
                        code != null ? code.name() : null));
    }

    //예외가 가진 코드, 없으면 fallback
    private static ErrorCode codeOf(Throwable e, ErrorCode fallback) {
        if (e instanceof CodedError coded && coded.getErrorCode() != null) {
            return coded.getErrorCode();
        }
        return fallback;
    }

    /**
     * 유저를 찾을 수 없는 경우
     */
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage(), codeOf(e, ErrorCode.USER_NOT_FOUND));
    }

    @ExceptionHandler(EventNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEventNotFound(EventNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage(), codeOf(e, ErrorCode.EVENT_NOT_FOUND));
    }

    /**
     * Refresh Token 오류
     */
    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException e) {
        return error(HttpStatus.UNAUTHORIZED, e.getMessage(), codeOf(e, ErrorCode.INVALID_REFRESH_TOKEN));
    }

    /**
     * 인증 실패
     */
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException e) {
        return error(HttpStatus.UNAUTHORIZED, e.getMessage(), codeOf(e, ErrorCode.INVALID_CREDENTIALS));
    }

    //로그인 실패 (잘못된 이메일/비밀번호). 이전에는 Exception 핸들러가 잡아 500 이 되었습니다.
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException e) {
        return error(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS.getDefaultMessage(),
                ErrorCode.INVALID_CREDENTIALS);
    }

    //잘못된 요청 (BadRequestException 포함)
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage(), codeOf(e, null));
    }

    //권한 없음 (예: 관리자 API에 일반 유저 접근)
    //Exception 핸들러가 먼저 잡아서 500이 되지 않도록 403으로 응답합니다
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return error(HttpStatus.FORBIDDEN, ErrorCode.ACCESS_DENIED.getDefaultMessage(), ErrorCode.ACCESS_DENIED);
    }

    //잘못된 파라미터 타입 (예: provider=ABC)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return error(HttpStatus.BAD_REQUEST, "잘못된 요청 값입니다: " + e.getName(), ErrorCode.INVALID_PARAMETER);
    }

    //예상하지 못한 서버 오류
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception e) {
        e.printStackTrace();
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", ErrorCode.INTERNAL_ERROR);
    }

    @ExceptionHandler(OAuthException.class)
    public ResponseEntity<ErrorResponse> handleOAuthException(OAuthException e) {
        e.printStackTrace();
        return error(HttpStatus.UNAUTHORIZED, e.getMessage(), codeOf(e, ErrorCode.OAUTH_FAILED));
    }

    //이메일 중복 (본문 status 도 409 로 맞췄습니다. 이전에는 본문만 401 이었습니다)
    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateEmailException(DuplicateEmailException e) {
        return error(HttpStatus.CONFLICT, e.getMessage(), codeOf(e, ErrorCode.EMAIL_ALREADY_EXISTS));
    }

    //업로드 파일이 spring.servlet.multipart.max-file-size / max-request-size 보다 큰 경우
    //(Exception 핸들러가 잡으면 500 이 되므로 413 과 이유를 알려줍니다)
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.FILE_TOO_LARGE.getDefaultMessage(), ErrorCode.FILE_TOO_LARGE);
    }

    //다른 유저의 데이터에 접근 (예: 내 이벤트가 아닌데 삭제)
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException e) {
        return error(HttpStatus.FORBIDDEN, e.getMessage(), codeOf(e, ErrorCode.ACCESS_DENIED));
    }

    //현재 상태 때문에 할 수 없는 요청 (예: 마지막 관리자 삭제, 처리 중인 문의 삭제)
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException e) {
        return error(HttpStatus.CONFLICT, e.getMessage(), codeOf(e, ErrorCode.DATA_CONFLICT));
    }

    @ExceptionHandler(InquiryNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleInquiryNotFound(InquiryNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage(), codeOf(e, ErrorCode.INQUIRY_NOT_FOUND));
    }

    //@Valid 검증 실패 (Exception 핸들러가 잡으면 500 이 되므로 400 과 첫 번째 오류를 알려줍니다)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null
                ? fieldError.getField() + ": " + fieldError.getDefaultMessage()
                : "잘못된 요청 값입니다";
        return error(HttpStatus.BAD_REQUEST, message, ErrorCode.VALIDATION_FAILED);
    }

    //JSON 형식 오류, 없는 enum 값 등
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REQUEST_BODY.getDefaultMessage(), ErrorCode.INVALID_REQUEST_BODY);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException e) {
        return error(HttpStatus.BAD_REQUEST, "필수 요청 값이 없습니다: " + e.getParameterName(), ErrorCode.MISSING_PARAMETER);
    }

    //DB 제약 조건 위반 (예: 동시에 같은 이메일로 변경, 같은 이벤트에 중복 참가 요청)
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException e) {
        return error(HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT.getDefaultMessage(), ErrorCode.DATA_CONFLICT);
    }
}
