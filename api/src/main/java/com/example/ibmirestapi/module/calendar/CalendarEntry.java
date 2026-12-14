package com.example.ibmirestapi.module.calendar;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("ORDERLIB.CALENDAR")
public class CalendarEntry {

    @TableId("CAL_DATE")
    private LocalDate calDate;

    /** WORKDAY | WEEKEND | HOLIDAY */
    @TableField("DAY_TYPE")
    private String dayType;

    @TableField("HOLIDAY_NAME")
    private String holidayName;

    @TableField("LUNAR_DATE")
    private String lunarDate;

    @TableField("EVENT_NOTE")
    private String eventNote;

    @TableField("SYNCED_AT")
    private LocalDateTime syncedAt;
}
