package com.fpt.nova.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/** Canonical error payload returned by every 4xx/5xx response. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Map<String, List<String>> fieldErrors) {
    public ApiError(String code, String message) {
        this(code, message, null);
    }
}
