package com.surepay.shared.web;

/**
 * The error body shape fixed in docs/ARCHITECTURE.md section 7. {@code param}
 * is null unless the error names a specific request field.
 */
public record ApiError(Body error) {

	public record Body(String type, String code, String message, String param, String requestId) {}

	public static ApiError of(String type, String code, String message, String param, String requestId) {
		return new ApiError(new Body(type, code, message, param, requestId));
	}
}
