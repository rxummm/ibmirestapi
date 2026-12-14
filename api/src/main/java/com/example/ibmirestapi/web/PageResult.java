package com.example.ibmirestapi.web;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class PageResult {

    private List<String> columns;
    private List<List<Object>> rows;
    private int page;
    private int size;
    private long totalElements;
}
