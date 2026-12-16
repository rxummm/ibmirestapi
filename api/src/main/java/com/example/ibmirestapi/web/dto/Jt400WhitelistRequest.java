package com.example.ibmirestapi.web.dto;

import lombok.Data;

/**
 * Body of a jt400 whitelist create request. {@code pattern} is used by the
 * command endpoint, {@code programPath} by the program endpoint.
 */
@Data
public class Jt400WhitelistRequest {

    private String pattern;

    private String programPath;

    private String remark;
}
