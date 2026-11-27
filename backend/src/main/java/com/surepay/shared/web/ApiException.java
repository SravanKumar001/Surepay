package com.surepay.shared.web;

import org.springframework.http.HttpStatus;

/**
 * A business-rule failure any module can throw to produce the fixed error
 * shape from docs/ARCHITECTURE.md section 7, instead of each module writing
 * its own {@code @ExceptionHandler}. Caught centrally by
 * {@link GlobalExceptionHandler}.
 */
public final class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String type;
	private final String code;
	private final String param;

	private ApiException(HttpStatus status, String type, String code, String message, String param) {
		super(message);
		this.status = status;
		this.type = type;
		this.code = code;
		this.param = param;
	}

	public static ApiException of(HttpStatus status, String type, String code, String message) {
		return new ApiException(status, type, code, message, null);
	}

	public static ApiException of(HttpStatus status, String type, String code, String message, String param) {
		return new ApiException(status, type, code, message, param);
	}

	public HttpStatus status() {
		return status;
	}

	public String type() {
		return type;
	}

	public String code() {
		return code;
	}

	public String param() {
		return param;
	}
}
