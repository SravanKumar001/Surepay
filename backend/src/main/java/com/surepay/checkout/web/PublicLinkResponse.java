package com.surepay.checkout.web;

public record PublicLinkResponse(String title, String description, long amount, String currency, String merchantName) {
}
