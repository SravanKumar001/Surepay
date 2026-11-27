package com.surepay.identity.web;

import java.util.List;

public record ListResponse<T>(List<T> data, boolean hasMore) {
}
