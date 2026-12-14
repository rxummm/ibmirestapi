package com.example.ibmirestapi.module.calendar;

import lombok.Data;

import java.time.LocalDate;

@Data
public class CalendarEventRequest {

    private LocalDate date;
    private String note;
}
