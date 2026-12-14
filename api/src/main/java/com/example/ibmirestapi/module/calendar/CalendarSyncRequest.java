package com.example.ibmirestapi.module.calendar;

import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class CalendarSyncRequest {

    private LocalDate from;
    private LocalDate to;

    /** 是否把周末写入表（false 时跳过周末）。 */
    private boolean includeWeekends = true;

    private List<Holiday> holidays = new ArrayList<>();

    /** 日期（yyyy-MM-dd）→ 农历文本。 */
    private Map<String, String> lunar = new LinkedHashMap<>();

    @Data
    public static class Holiday {
        private LocalDate date;
        private String name;
    }
}
