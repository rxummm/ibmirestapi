package com.example.ibmirestapi.module.calendar;

import lombok.Data;

import java.time.LocalDate;

/**
 * One row of the control-database HOLIDAY table.
 * {@code dayType} is H (holiday) or W (adjusted working day).
 */
@Data
public class Holiday {

    private LocalDate date;
    private String nameZh;
    private String nameEn;
    private String dayType;
}
