package com.surepay.shared.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Translates exceptions into the fixed error shape from
 * docs/ARCHITECTURE.md section 7. Modules throw {@link ApiException} for
 * business-rule failures rather than writing their own handlers.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ApiError> onApiException(ApiException ex) {
		return error(ex.status(), ex.type(), ex.code(), ex.getMessage(), ex.param());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiError> onValidation(MethodArgumentNotValidException ex) {
		FieldError fieldError = ex.getBindingResult().getFieldError();
		String param = fieldError != null ? fieldError.getField() : null;
		String message = fieldError != null ? fieldError.getDefaultMessage() : "Validation failed";
		return error(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error", message, param);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiError> onUnreadable(HttpMessageNotReadableException ex) {
		return error(HttpStatus.BAD_REQUEST, "invalid_request_error", "malformed_request",
				"The request body could not be parsed", null);
	}

	@ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
	public ResponseEntity<ApiError> onNotFound() {
		return error(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Resource not found", null);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiError> onUnexpected(Exception ex) {
		log.error("Unhandled exception", ex);
		return error(HttpStatus.INTERNAL_SERVER_ERROR, "api_error", "internal_error",
				"An unexpected error occurred", null);
	}

	private ResponseEntity<ApiError> error(HttpStatus status, String type, String code, String message,
			String param) {
		String requestId = MDC.get(RequestIdFilter.MDC_KEY);
		return ResponseEntity.status(status).body(ApiError.of(type, code, message, param, requestId));
	}
}
