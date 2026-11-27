package com.surepay.identity.web;

public record MeResponse(String userId, String merchantId, String email, String role) {
}
