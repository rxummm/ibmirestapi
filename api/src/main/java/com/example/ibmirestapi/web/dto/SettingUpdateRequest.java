package com.example.ibmirestapi.web.dto;

import lombok.Data;

/**
 * Body of {@code PUT /api/v1/admin/settings/{key}}.
 */
@Data
public class SettingUpdateRequest {

    private String value;
}
