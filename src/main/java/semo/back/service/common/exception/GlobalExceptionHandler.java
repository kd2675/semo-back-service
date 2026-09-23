package semo.back.service.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import web.common.core.response.base.dto.ResponseErrorDTO;
import web.common.core.response.base.exception.GeneralException;
import web.common.core.response.base.vo.Code;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(GeneralException.class)
    public ResponseEntity<ResponseErrorDTO> handleGeneralException(GeneralException ex) {
        Code errorCode = ex.getErrorCode();

        log.warn(
                "GeneralException: code={}, status={}, message={}",
                errorCode,
                errorCode.getHttpStatus().value(),
                ex.getMessage());

        ResponseErrorDTO errorResponse = ResponseErrorDTO.of(errorCode, ex.getMessage());

        return new ResponseEntity<>(errorResponse, errorCode.getHttpStatus());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ResponseErrorDTO> handleValidationException(
            MethodArgumentNotValidException ex, WebRequest request) {
        BindingResult bindingResult = ex.getBindingResult();
        var fieldErrors =
                bindingResult.getFieldErrors().stream()
                        .map(
                                error ->
                                        String.format(
                                                "%s (%s)",
                                                error.getField(), error.getDefaultMessage()))
                        .collect(Collectors.toList());

        log.warn(
                "Validation failed: path={}, errors={}",
                request.getDescription(false).replace("uri=", ""),
                fieldErrors);

        String message =
                bindingResult.getAllErrors().stream()
                        .map(ObjectError::getDefaultMessage)
                        .filter(value -> value != null && !value.isBlank())
                        .distinct()
                        .limit(3)
                        .collect(Collectors.joining(" "));
        ResponseErrorDTO errorResponse =
                ResponseErrorDTO.of(
                        Code.VALIDATION_ERROR, message.isBlank() ? "입력 값을 확인해주세요." : message);

        return new ResponseEntity<>(errorResponse, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResponseErrorDTO> handleUnreadableRequest(
            HttpMessageNotReadableException ex) {
        log.warn("Request body could not be read: type={}", ex.getClass().getSimpleName());

        return ResponseEntity.badRequest()
                .body(
                        ResponseErrorDTO.of(
                                Code.VALIDATION_ERROR, "입력 형식이 올바르지 않습니다. 날짜와 숫자 등을 확인해주세요."));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ResponseErrorDTO> handleRequestTypeMismatch(
            MethodArgumentTypeMismatchException ex) {
        log.warn("Request parameter type mismatch: parameter={}", ex.getName());

        return ResponseEntity.badRequest()
                .body(
                        ResponseErrorDTO.of(
                                Code.VALIDATION_ERROR, "요청 값의 형식이 올바르지 않습니다. 주소와 선택 값을 확인해주세요."));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ResponseErrorDTO> handleMissingRequestParameter(
            MissingServletRequestParameterException ex) {
        log.warn("Required request parameter missing: parameter={}", ex.getParameterName());

        return ResponseEntity.badRequest()
                .body(
                        ResponseErrorDTO.of(
                                Code.VALIDATION_ERROR, "필수 요청 값이 누락되었습니다. 화면을 새로고침한 뒤 다시 시도해주세요."));
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ResponseErrorDTO> handleNoHandlerFoundException(
            NoHandlerFoundException ex) {
        log.warn("Endpoint not found: method={}, path={}", ex.getHttpMethod(), ex.getRequestURL());

        ResponseErrorDTO errorResponse = ResponseErrorDTO.of(Code.NOT_FOUND, "Endpoint not found");

        return new ResponseEntity<>(errorResponse, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ResponseErrorDTO> handleNoResourceFoundException(
            NoResourceFoundException ex) {
        log.warn(
                "Endpoint not found: method={}, path={}", ex.getHttpMethod(), ex.getResourcePath());

        ResponseErrorDTO errorResponse = ResponseErrorDTO.of(Code.NOT_FOUND, "Endpoint not found");

        return new ResponseEntity<>(errorResponse, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ResponseErrorDTO> handleMethodNotSupportedException(
            HttpRequestMethodNotSupportedException ex) {
        log.warn(
                "HTTP method not allowed: method={}, supported={}",
                ex.getMethod(),
                ex.getSupportedHttpMethods());

        ResponseErrorDTO errorResponse =
                ResponseErrorDTO.of(Code.METHOD_NOT_ALLOWED, "HTTP method not allowed");

        return new ResponseEntity<>(errorResponse, HttpStatus.METHOD_NOT_ALLOWED);
    }

    /**
     * 예상하지 못한 서버 예외를 공통 오류 응답으로 변환한다.
     *
     * 처리 규칙: 서버 로그에는 원인 예외를 남기고 클라이언트에는 공통 INTERNAL_SERVER_ERROR 코드와 일반 메시지를 반환한다.
     *
     * 주의: 내부 예외 메시지나 스택을 응답 본문에 그대로 포함하지 않는다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseErrorDTO> handleGlobalException(Exception ex) {
        log.error("Unexpected exception occurred", ex);

        ResponseErrorDTO errorResponse =
                ResponseErrorDTO.of(Code.INTERNAL_SERVER_ERROR, "An unexpected error occurred");

        return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
    }
}
