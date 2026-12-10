package com.social.gatherly.exception;

import com.social.gatherly.dto.ErrorResponse;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.io.EOFException;

import static org.assertj.core.api.Assertions.assertThat;

//An upload the app cut off (timeout, lost connection) used to end in a 500 with a ~160-line stack trace:
//MultipartException "Failed to parse multipart servlet request" caused by ClientAbortException: EOFException.
class UploadAbortHandlingTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static MultipartException abortedUpload() {
        return new MultipartException("Failed to parse multipart servlet request",
                new IllegalStateException("Processing of multipart/form-data request failed",
                        new ClientAbortException(new EOFException())));
    }

    @Test
    void abortedMultipartIsA400WithUploadFailedCode() {
        ResponseEntity<ErrorResponse> response = handler.handleMultipart(abortedUpload());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo("UPLOAD_FAILED");
        assertThat(response.getBody().getStatus()).isEqualTo(400);
    }

    @Test
    void clientAbortReachingTheGenericHandlerIsNotA500() {
        ResponseEntity<ErrorResponse> response = handler.handleException(
                new RuntimeException("wrapped", new ClientAbortException(new EOFException())));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getCode()).isEqualTo("UPLOAD_FAILED");
    }

    @Test
    void otherExceptionsStayInternalErrors() {
        ResponseEntity<ErrorResponse> response = handler.handleException(new IllegalStateException("boom"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getCode()).isEqualTo("INTERNAL_ERROR");
    }

    @Test
    void tooLargeUploadKeepsItsOwnCode() {
        ResponseEntity<ErrorResponse> response = handler.handleMaxUploadSize(new MaxUploadSizeExceededException(10));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody().getCode()).isEqualTo("FILE_TOO_LARGE");
    }

    @Test
    void rootCauseFindsTheInnermostException() {
        assertThat(GlobalExceptionHandler.rootCause(abortedUpload())).isInstanceOf(EOFException.class);
        assertThat(GlobalExceptionHandler.isClientAbort(abortedUpload())).isTrue();
        assertThat(GlobalExceptionHandler.isClientAbort(new EOFException())).isFalse();
    }
}
