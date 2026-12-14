package com.example.ibmirestapi.web.dto;

import lombok.Data;

/**
 * Create payload for a MENU row. {@code menuKey} and {@code titleKey} are
 * required; {@code zone} defaults to WORK and {@code sortNo} to 0.
 */
@Data
public class MenuRequest {

    private String menuKey;
    private String parentKey;
    private String titleKey;
    private String path;
    private String icon;
    private Integer sortNo;
    private String zone;
    private String enabled;
}
