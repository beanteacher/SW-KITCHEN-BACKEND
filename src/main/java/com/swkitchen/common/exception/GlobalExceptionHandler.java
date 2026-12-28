package com.swkitchen.common.exception;

import com.swkitchen.common.dto.ErrorResponse;
import com.swkitchen.common.payment.PaymentGatewayException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 모든 실패 응답을 여기서 만든다. */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ErrorResponse> handleApp(AppException e) {
        return toResponse(e.getErrorCode(), e.getErrors());
    }

    /** 결제 업체를 부르지 못했다. 업체 응답에 개인정보가 있을 수 있어 메시지만 남긴다 */
    @ExceptionHandler(PaymentGatewayException.class)
    public ResponseEntity<ErrorResponse> handlePaymentGateway(PaymentGatewayException e) {
        log.warn("결제 업체 호출 실패: {}", e.getMessage());
        return toResponse(ErrorCode.PAYMENT_GATEWAY_ERROR, null);
    }

    /**
     * {@code @Valid} 실패. {@code field} 는 요청 본문 경로 그대로 (예: {@code options[1].widthMm}).
     * 쿼리 파라미터 타입이 틀리면 Spring 기본 메시지에 내부 클래스 이름이 들어 있어 바꿔 준다
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        List<ErrorResponse.FieldError> errors = e.getBindingResult().getFieldErrors().stream()
            .map(fe -> new ErrorResponse.FieldError(
                fe.getField(),
                fe.isBindingFailure() ? "값이 올바르지 않습니다." : fe.getDefaultMessage()))
            .toList();
        return toResponse(ErrorCode.VALIDATION_ERROR, errors);
    }

    // HandlerMethodValidationException: 쿼리 파라미터에 단 검사(@Size 등)가 틀림
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
        HandlerMethodValidationException.class})
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception e) {
        return toResponse(ErrorCode.VALIDATION_ERROR, null);
    }

    /** {@code @PreAuthorize} 실패. 로그인은 했지만 권한이 없다 */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return toResponse(ErrorCode.FORBIDDEN, null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException e) {
        return toResponse(ErrorCode.NOT_FOUND, null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return toResponse(ErrorCode.METHOD_NOT_ALLOWED, null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException e) {
        return toResponse(ErrorCode.UNSUPPORTED_MEDIA_TYPE, null);
    }

    /** 업로드 크기 초과. 한도는 application.yml 의 multipart 설정(견적 첨부 20MB)이다 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException e, HttpServletRequest request) {
        boolean image = request.getRequestURI().startsWith("/api/v1/admin/image");
        return toResponse(image ? ErrorCode.IMAGE_TOO_LARGE : ErrorCode.FILE_TOO_LARGE, null);
    }

    /** 같은 행을 다른 트랜잭션이 먼저 바꿨다 */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(ObjectOptimisticLockingFailureException e) {
        return toResponse(ErrorCode.CONCURRENT_MODIFICATION, null);
    }

    /** 내부 정보는 응답에 넣지 않고 로그에만 남긴다 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        log.error("Unexpected exception", e);
        return toResponse(ErrorCode.INTERNAL_ERROR, null);
    }

    private ResponseEntity<ErrorResponse> toResponse(ErrorCode code, List<ErrorResponse.FieldError> errors) {
        return ResponseEntity.status(code.getStatus())
            .body(ErrorResponse.of(code.name(), code.getMessage(), errors));
    }
}
