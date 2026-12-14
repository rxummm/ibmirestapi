package com.example.ibmirestapi.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "INVALID_REQUEST"),
    INVALID_CLIENT(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT"),
    INVALID_SCOPE(HttpStatus.FORBIDDEN, "INVALID_SCOPE"),
    SERVER_NOT_FOUND(HttpStatus.NOT_FOUND, "SERVER_NOT_FOUND"),
    SERVER_FORBIDDEN(HttpStatus.FORBIDDEN, "SERVER_FORBIDDEN"),
    MODULE_NOT_ENABLED_ON_SERVER(HttpStatus.NOT_FOUND, "MODULE_NOT_ENABLED_ON_SERVER"),
    TABLE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "TABLE_NOT_ALLOWED"),
    IBM_I_ERROR(HttpStatus.BAD_GATEWAY, "IBM_I_ERROR"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");

    private final HttpStatus status;
    private final String code;

    ErrorCode(HttpStatus status, String code) {
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
