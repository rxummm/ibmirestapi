package com.example.ibmirestapi.web;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class PageResult {

    private List<String> columns;
    private List<List<Object>> rows;
    private long page;
    private long size;
    private long totalElements;
}
