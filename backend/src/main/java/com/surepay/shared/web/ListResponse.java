package com.surepay.shared.web;

import java.util.List;

/** The list envelope from docs/ARCHITECTURE.md section 7: newest first, with a has-more flag. */
public record ListResponse<T>(List<T> data, boolean hasMore) {
}
