package com.example.ibmirestapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class MenuNode {

    private String menuKey;
    private String titleKey;
    private String path;
    private String icon;
    /**
     * 0 = hidden, 1 = visible but needs authorization, 2 = usable.
     */
    private Integer level;
    private String zone;
    private Integer sortNo;
    private String parentKey;
    private List<MenuNode> children;
}
