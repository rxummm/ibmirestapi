package com.example.ibmirestapi.web;

import lombok.Data;
import org.slf4j.MDC;

@Data
public class ApiResponse<T> {

    private String code;
    private String message;
    private T data;
    private String traceId;

    public static <T> ApiResponse<T> ok(T data) {
        ApiResponse<T> response = new ApiResponse<>();
        response.code = "OK";
        response.message = "success";
        response.data = data;
        response.traceId = MDC.get("traceId");
        return response;
    }

    public static <T> ApiResponse<T> error(String code, String message) {
        ApiResponse<T> response = new ApiResponse<>();
        response.code = code;
        response.message = message;
        response.traceId = MDC.get("traceId");
        return response;
    }
}
