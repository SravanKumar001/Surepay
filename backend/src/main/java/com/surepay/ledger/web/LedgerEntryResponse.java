package com.surepay.ledger.web;

public record LedgerEntryResponse(String account, String direction, long amount) {
}
