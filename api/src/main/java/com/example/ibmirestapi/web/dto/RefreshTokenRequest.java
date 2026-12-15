package com.example.ibmirestapi.web.dto;

import lombok.Data;

/**
 * Optional body for the refresh-token and logout endpoints. The token may
 * also be sent as an {@code Authorization: Bearer ...} header.
 */
@Data
public class RefreshTokenRequest {

    private String refreshToken;
}
