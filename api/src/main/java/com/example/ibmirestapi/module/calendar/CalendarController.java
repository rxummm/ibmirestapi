package com.example.ibmirestapi.module.calendar;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.ibmirestapi.capability.RequiresCapability;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calendar module: stores a generated calendar (workdays, weekends, holidays,
 * lunar dates) into a fixed IBM i table. The frontend computes the calendar
 * data; the API applies the rules and persists it.
 */
@RestController
@RequestMapping("/api/v1/servers/{serverId}")
@RequiredArgsConstructor
@RequiresCapability("calendar")
public class CalendarController {

    private static final long MAX_DAYS = 366;

    private final CalendarMapper calendarMapper;

    @GetMapping("/calendar")
    @PreAuthorize("hasAuthority('SCOPE_calendar.read')")
    public ApiResponse<List<CalendarEntry>> list(
            @PathVariable String serverId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(calendarMapper.selectList(new QueryWrapper<CalendarEntry>()
                .between("CAL_DATE", from, to)
                .orderByAsc("CAL_DATE")));
    }

    @PostMapping("/calendar/sync")
    @PreAuthorize("hasAuthority('SCOPE_calendar.write')")
    public ApiResponse<Map<String, Object>> sync(
            @PathVariable String serverId,
            @RequestBody CalendarSyncRequest request) {
        LocalDate from = request.getFrom();
        LocalDate to = request.getTo();
        if (from == null || to == null || to.isBefore(from)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "from/to is invalid");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Range is too large (max " + MAX_DAYS + " days)");
        }

        Map<LocalDate, String> holidays = new HashMap<>();
        request.getHolidays().forEach(holiday -> {
            if (holiday.getDate() != null) {
                holidays.put(holiday.getDate(), holiday.getName());
            }
        });

        // Preserve manually added events across the replace.
        Map<LocalDate, String> events = new HashMap<>();
        calendarMapper.selectList(new QueryWrapper<CalendarEntry>()
                        .between("CAL_DATE", from, to)
                        .isNotNull("EVENT_NOTE"))
                .forEach(entry -> events.put(entry.getCalDate(), entry.getEventNote()));

        // Idempotent: replace the whole range.
        calendarMapper.delete(new QueryWrapper<CalendarEntry>().between("CAL_DATE", from, to));

        List<CalendarEntry> entries = new ArrayList<>();
        int workdays = 0;
        int weekends = 0;
        int holidayCount = 0;

        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            String holidayName = holidays.get(day);
            boolean weekend = day.getDayOfWeek() == DayOfWeek.SATURDAY
                    || day.getDayOfWeek() == DayOfWeek.SUNDAY;

            String dayType;
            if (holidayName != null) {
                dayType = "HOLIDAY";
                holidayCount++;
            } else if (weekend) {
                if (!request.isIncludeWeekends()) {
                    continue;
                }
                dayType = "WEEKEND";
                weekends++;
            } else {
                dayType = "WORKDAY";
                workdays++;
            }

            CalendarEntry entry = new CalendarEntry();
            entry.setCalDate(day);
            entry.setDayType(dayType);
            entry.setHolidayName(holidayName);
            entry.setLunarDate(request.getLunar() == null ? null : request.getLunar().get(day.toString()));
            entry.setEventNote(events.get(day));
            entry.setSyncedAt(LocalDateTime.now());
            entries.add(entry);
        }
        entries.forEach(calendarMapper::insert);

        return ApiResponse.ok(syncResult(entries, workdays, weekends, holidayCount));
    }

    @PostMapping("/calendar/event")
    @PreAuthorize("hasAuthority('SCOPE_calendar.write')")
    public ApiResponse<CalendarEntry> saveEvent(
            @PathVariable String serverId,
            @RequestBody CalendarEventRequest request) {
        if (request.getDate() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "date is required");
        }
        String note = request.getNote() == null ? "" : request.getNote().trim();
        if (note.length() > 200) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "note is too long (max 200)");
        }

        CalendarEntry entry = calendarMapper.selectById(request.getDate());
        if (entry == null) {
            entry = new CalendarEntry();
            entry.setCalDate(request.getDate());
            boolean weekend = request.getDate().getDayOfWeek() == DayOfWeek.SATURDAY
                    || request.getDate().getDayOfWeek() == DayOfWeek.SUNDAY;
            entry.setDayType(weekend ? "WEEKEND" : "WORKDAY");
            entry.setEventNote(note.isEmpty() ? null : note);
            entry.setSyncedAt(LocalDateTime.now());
            calendarMapper.insert(entry);
        } else {
            entry.setEventNote(note.isEmpty() ? null : note);
            entry.setSyncedAt(LocalDateTime.now());
            calendarMapper.updateById(entry);
        }
        return ApiResponse.ok(entry);
    }

    private Map<String, Object> syncResult(List<CalendarEntry> entries, int workdays, int weekends, int holidays) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", entries.size());
        result.put("workdays", workdays);
        result.put("weekends", weekends);
        result.put("holidays", holidays);
        return result;
    }
}
