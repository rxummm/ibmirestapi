package com.example.ibmirestapi.module.calendar;

import com.example.ibmirestapi.web.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Holiday calendar: read access for every signed-in user, maintenance for
 * administrators ({@code ibmi.admin}).
 */
@RestController
@RequiredArgsConstructor
public class HolidayController {

    private final HolidayService holidayService;

    @GetMapping("/api/v1/calendar/holidays")
    public ApiResponse<List<Holiday>> holidays(
            @RequestParam(required = false) Integer year) {
        return ApiResponse.ok(holidayService.list(year));
    }

    @GetMapping("/api/v1/admin/calendar/holidays")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<List<Holiday>> adminHolidays(
            @RequestParam(required = false) Integer year) {
        return ApiResponse.ok(holidayService.list(year));
    }

    @PostMapping("/api/v1/admin/calendar/holidays")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Holiday> save(
            @RequestBody Holiday request,
            JwtAuthenticationToken authentication) {
        return ApiResponse.ok(holidayService.save(request, authentication.getToken().getSubject()));
    }

    @DeleteMapping("/api/v1/admin/calendar/holidays")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, String>> delete(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            JwtAuthenticationToken authentication) {
        return delete(date, authentication, "已删除");
    }

    @DeleteMapping("/api/v1/admin/calendar/holidays/{date}")
    @PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
    public ApiResponse<Map<String, String>> deleteByPath(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            JwtAuthenticationToken authentication) {
        return delete(date, authentication, "已删除");
    }

    private ApiResponse<Map<String, String>> delete(LocalDate date,
                                                    JwtAuthenticationToken authentication,
                                                    String message) {
        holidayService.delete(date, authentication.getToken().getSubject());
        return ApiResponse.ok(Map.of("message", message));
    }
}
