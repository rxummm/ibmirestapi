package com.example.ibmirestapi.web;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/**
 * Idempotency-key guard for mutating requests.
 *
 * <p>When a request carries an {@code Idempotency-Key} header the key is
 * stored per client in IDEMPOTENCY_KEY. Repeating the same key within 24 hours
 * returns 409 instead of running the operation twice.
 */
@Slf4j
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    private static final Set<String> MUTATING = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final int MAX_KEY = 200;
    private static final int MAX_PATH = 255;

    private final JdbcTemplate controlJdbcTemplate;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER);
        String client = authenticatedSubject();
        if (key == null || key.isBlank() || client == null
                || !MUTATING.contains(request.getMethod().toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }

        String value = key.trim();
        if (value.length() > MAX_KEY) {
            value = value.substring(0, MAX_KEY);
        }
        String path = request.getRequestURI();
        if (path.length() > MAX_PATH) {
            path = path.substring(0, MAX_PATH);
        }
        Timestamp now = Timestamp.from(Instant.now());
        Timestamp cutoff = Timestamp.from(Instant.now().minus(24, ChronoUnit.HOURS));

        try {
            Long duplicates = controlJdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM IDEMPOTENCY_KEY"
                            + " WHERE CLIENT_ID = ? AND KEY_VALUE = ? AND CREATED_AT > ?",
                    Long.class, client, value, cutoff);
            if (duplicates != null && duplicates > 0) {
                conflict(response);
                return;
            }
            // An expired row with the same primary key must go before the insert.
            controlJdbcTemplate.update(
                    "DELETE FROM IDEMPOTENCY_KEY WHERE CLIENT_ID = ? AND KEY_VALUE = ?", client, value);
            controlJdbcTemplate.update(
                    "INSERT INTO IDEMPOTENCY_KEY (CLIENT_ID, KEY_VALUE, METHOD, PATH, CREATED_AT, STATUS_CODE)"
                            + " VALUES (?,?,?,?,?,?)",
                    client, value, request.getMethod().toUpperCase(), path, now, null);
        } catch (DuplicateKeyException e) {
            conflict(response);
            return;
        } catch (DataAccessException e) {
            // Control database unavailable: do not block the business request.
            log.warn("Idempotency store unavailable: {}", e.getMostSpecificCause().getMessage());
            filterChain.doFilter(request, response);
            return;
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            try {
                controlJdbcTemplate.update(
                        "UPDATE IDEMPOTENCY_KEY SET STATUS_CODE = ? WHERE CLIENT_ID = ? AND KEY_VALUE = ?",
                        response.getStatus(), client, value);
            } catch (DataAccessException e) {
                log.debug("Could not record the idempotent response status: {}",
                        e.getMostSpecificCause().getMessage());
            }
        }
    }

    private void conflict(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(
                "{\"code\":\"CONFLICT\",\"message\":\"重复的请求：Idempotency-Key 已在 24 小时内使用\"}");
    }

    private String authenticatedSubject() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        String name = authentication.getName();
        if (name == null || name.isBlank() || "anonymousUser".equals(name)) {
            return null;
        }
        return name;
    }
}
