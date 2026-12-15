package com.example.ibmirestapi.module.calendar;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/**
 * Holiday calendar stored in the control database. The frontend no longer
 * keeps its own holiday constants: the API serves them and administrators can
 * maintain them through the admin endpoints.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HolidayService {

    private static final String COLUMNS = "HOL_DATE, NAME_ZH, NAME_EN, DAY_TYPE";
    private static final String HOLIDAY = "H";
    private static final String WORKDAY = "W";

    private static final RowMapper<Holiday> MAPPER = (rs, rowNum) -> {
        Holiday holiday = new Holiday();
        holiday.setDate(rs.getDate("HOL_DATE").toLocalDate());
        holiday.setNameZh(rs.getString("NAME_ZH"));
        holiday.setNameEn(rs.getString("NAME_EN"));
        holiday.setDayType(rs.getString("DAY_TYPE"));
        return holiday;
    };

    private final JdbcTemplate controlJdbcTemplate;

    /**
     * @param year calendar year, or null for every stored row
     */
    public List<Holiday> list(Integer year) {
        if (year == null) {
            return controlJdbcTemplate.query(
                    "SELECT " + COLUMNS + " FROM HOLIDAY ORDER BY HOL_DATE", MAPPER);
        }
        return controlJdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM HOLIDAY WHERE HOL_DATE BETWEEN ? AND ? ORDER BY HOL_DATE",
                MAPPER, Date.valueOf(LocalDate.of(year, 1, 1)),
                Date.valueOf(LocalDate.of(year, 12, 31)));
    }

    @Transactional("controlTransactionManager")
    public Holiday save(Holiday request, String admin) {
        if (request == null || request.getDate() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "date is required");
        }
        String dayType = normalizeDayType(request.getDayType());
        String nameZh = trimToNull(request.getNameZh());
        String nameEn = trimToNull(request.getNameEn());
        Date holidayDate = Date.valueOf(request.getDate());

        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM HOLIDAY WHERE HOL_DATE = ?", Long.class, holidayDate);
        if (count != null && count > 0) {
            controlJdbcTemplate.update(
                    "UPDATE HOLIDAY SET NAME_ZH = ?, NAME_EN = ?, DAY_TYPE = ? WHERE HOL_DATE = ?",
                    nameZh, nameEn, dayType, holidayDate);
        } else {
            controlJdbcTemplate.update(
                    "INSERT INTO HOLIDAY (" + COLUMNS + ") VALUES (?,?,?,?)",
                    holidayDate, nameZh, nameEn, dayType);
        }
        log.info("audit holiday-save admin={} date={} dayType={}", admin, request.getDate(), dayType);
        return find(request.getDate());
    }

    @Transactional("controlTransactionManager")
    public void delete(LocalDate date, String admin) {
        if (date == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "date is required");
        }
        int deleted = controlJdbcTemplate.update(
                "DELETE FROM HOLIDAY WHERE HOL_DATE = ?", Date.valueOf(date));
        if (deleted == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Holiday not found: " + date);
        }
        log.info("audit holiday-delete admin={} date={}", admin, date);
    }

    private Holiday find(LocalDate date) {
        return controlJdbcTemplate.queryForObject(
                "SELECT " + COLUMNS + " FROM HOLIDAY WHERE HOL_DATE = ?", MAPPER, Date.valueOf(date));
    }

    private String normalizeDayType(String dayType) {
        if (!StringUtils.hasText(dayType)) {
            return HOLIDAY;
        }
        String value = dayType.trim().toUpperCase();
        if (!HOLIDAY.equals(value) && !WORKDAY.equals(value)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "dayType must be H or W");
        }
        return value;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
