package com.social.gatherly.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

//클라이언트가 번역 키를 찾기 위한 안정적인 에러 코드입니다.
//ErrorResponse.code 로 내려가며, 이름(name())은 절대 바꾸지 마세요 (앱의 번역 키와 1:1 대응).
//message 는 기존과 같은 기본(한국어) 문구로, 로그와 이전 버전 앱을 위해 그대로 내려갑니다.
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    //---- 공통 ----
    INTERNAL_ERROR("Internal Server Error"),
    NOT_FOUND("요청한 주소가 없습니다"),
    ACCESS_DENIED("접근 권한이 없습니다"),
    INVALID_PARAMETER("잘못된 요청 값입니다"),
    VALIDATION_FAILED("잘못된 요청 값입니다"),
    INVALID_REQUEST_BODY("요청 본문을 읽을 수 없습니다"),
    MISSING_PARAMETER("필수 요청 값이 없습니다"),
    DATA_CONFLICT("다른 데이터와 충돌하여 처리할 수 없습니다"),
    INVALID_PAGE("페이지 번호는 0 이상이어야 합니다"),
    SERVER_BUSY("서버가 바쁩니다. 잠시 후 다시 시도해 주세요"),
    //로그인/비밀번호/회원가입 요청이 너무 많음 (429, Retry-After 헤더에 다시 시도할 수 있는 초)
    TOO_MANY_REQUESTS("요청이 너무 많습니다. 잠시 후 다시 시도해 주세요"),

    //---- 인증 / 계정 ----
    USER_NOT_FOUND("유저가 없습니다"),
    INVALID_CREDENTIALS("이메일 또는 비밀번호가 올바르지 않습니다"),
    EMAIL_ALREADY_EXISTS("이미 사용중인 이메일입니다"),
    SOCIAL_EMAIL_IMMUTABLE("소셜 계정은 이메일을 변경할 수 없습니다"),
    LOCAL_ACCOUNT_ONLY("로컬 계정만 요청 가능합니다"),
    WRONG_CURRENT_PASSWORD("현재 비밀번호가 일치하지 않습니다"),
    PASSWORD_REQUIRED("비밀번호가 누락되었습니다"),
    PASSWORD_MISMATCH("비밀번호가 일치하지 않습니다"),
    NAME_REQUIRED("이름을 입력해 주세요"),
    INVALID_REFRESH_TOKEN("Refresh Token이 유효하지 않습니다"),
    OAUTH_FAILED("소셜 로그인에 실패했습니다"),
    KAKAO_EMAIL_REQUIRED("카카오 이메일 제공 동의가 필요합니다"),
    KAKAO_APP_MISMATCH("이 서버에서 사용할 수 없는 카카오 로그인입니다. 앱을 최신 버전으로 설치해 주세요"),

    //---- 이벤트 ----
    EVENT_NOT_FOUND("이벤트가 없습니다"),
    END_BEFORE_START("종료일은 시작일보다 빠를 수 없습니다"),
    NOT_EVENT_HOST("이벤트 호스트만 할 수 있습니다"),
    NO_IMAGES("이미지가 없습니다"),
    INVALID_IMAGE_TYPE("이미지 파일만 업로드할 수 있습니다"),
    FILE_TOO_LARGE("이미지 파일이 너무 큽니다 (최대 10MB)"),
    TOO_MANY_IMAGES("한 번에 올릴 수 있는 이미지 수를 초과했습니다 (최대 10장)"),
    //업로드 요청 본문이 끝까지 오지 않음 (앱의 시간 초과, 네트워크 끊김 등으로 multipart 를 읽지 못함)
    UPLOAD_FAILED("이미지 업로드가 중간에 끊겼습니다. 다시 시도해 주세요"),
    //실제 이미지이지만 서버가 읽을 수 없는 형식 (예: HEIC/HEIF). JPEG, PNG, WebP, GIF, BMP 만 지원합니다.
    UNSUPPORTED_IMAGE_FORMAT("지원하지 않는 이미지 형식입니다 (JPEG, PNG, WebP, GIF 만 가능)"),
    //이벤트 생성 시 보낸 미리 올린 이미지(token)가 없음 (만료되어 정리되었거나 다른 유저의 이미지)
    STAGED_IMAGE_NOT_FOUND("업로드한 이미지를 찾을 수 없습니다. 사진을 다시 올려 주세요"),

    //---- 참가 ----
    HOST_CANNOT_REQUEST("호스트는 자신의 이벤트에 참가 요청을 보낼 수 없습니다"),
    ALREADY_REQUESTED("이미 요청한 유저입니다"),
    PARTICIPANT_NOT_FOUND("참가 요청이 없습니다"),
    EVENT_FULL("최대 참가자 수를 초과했습니다"),
    JOIN_EVENT_FULL("정원이 가득 찬 이벤트에는 참가 요청을 보낼 수 없습니다"),
    ALREADY_APPROVED("이미 승인된 참가자입니다"),
    ONLY_PENDING_REJECTABLE("대기 중인 신청만 거절할 수 있습니다"),
    ONLY_PENDING_CANCELLABLE("대기 중인 신청만 취소할 수 있습니다"),
    ONLY_APPROVED_REMOVABLE("승인된 참가자만 삭제할 수 있습니다"),
    NOT_APPROVED_PARTICIPANT("승인된 참가자만 가능합니다"),

    //---- 관리자 / 문의 ----
    CANNOT_CHANGE_OWN_ROLE("자신의 권한은 변경할 수 없습니다"),
    LAST_ADMIN("마지막 관리자는 변경하거나 삭제할 수 없습니다"),
    CANNOT_CHANGE_OWN_EMAIL("자신의 이메일은 관리자 화면에서 변경할 수 없습니다"),
    CANNOT_DELETE_SELF("자신의 계정은 삭제할 수 없습니다"),
    CAPACITY_BELOW_APPROVED("최대 참가자 수는 승인된 참가자 수보다 작을 수 없습니다"),
    INQUIRY_NOT_FOUND("문의가 없습니다"),
    INQUIRY_NOT_OPEN("접수 상태의 문의만 삭제할 수 있습니다");

    private final String defaultMessage;
}
