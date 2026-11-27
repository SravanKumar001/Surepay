package com.surepay.shared.idempotency;

/**
 * What an idempotent action produced: an HTTP status and a JSON body to
 * store and, on replay, return again unchanged. {@code replayed} is true
 * only when {@link IdempotencyService#execute} returned a stored response
 * instead of running the action.
 */
public record IdempotencyOutcome(int status, String bodyJson, boolean replayed) {

	public IdempotencyOutcome(int status, String bodyJson) {
		this(status, bodyJson, false);
	}
}
