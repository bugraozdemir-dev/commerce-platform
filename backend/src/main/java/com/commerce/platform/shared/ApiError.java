package com.commerce.platform.shared;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** Standart hata gövdesi. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Map<String, String> fieldErrors) {
    public static ApiError of(String code, String message) {
        return new ApiError(code, message, null);
    }
}
