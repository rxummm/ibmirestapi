package com.example.ibmirestapi.control;

import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * In-app notification centre. Every query is scoped to the logged-in
 * username so a user can only read or mark their own messages.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final JdbcTemplate controlJdbcTemplate;

    public void notifyUser(String username, String title, String content, String link) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        controlJdbcTemplate.update(
                "INSERT INTO NOTIFICATION (ID, USERNAME, TITLE, CONTENT, LINK, READ_FLAG, CREATED_AT)"
                        + " VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID().toString(), username.trim().toUpperCase(),
                truncate(title, 120), truncate(content, 500), truncate(link, 255), "N",
                Timestamp.from(Instant.now()));
    }

    public Map<String, Object> list(String username, int page, int size) {
        String user = user(username);
        if (page < 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "page 不能小于 0");
        }
        if (size < 1 || size > 100) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "size 必须在 1 到 100 之间");
        }

        Long total = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM NOTIFICATION WHERE USERNAME = ?", Long.class, user);
        long totalElements = total == null ? 0 : total;

        List<Map<String, Object>> rows = controlJdbcTemplate.queryForList(
                "SELECT ID, TITLE, CONTENT, LINK, READ_FLAG, CREATED_AT FROM NOTIFICATION"
                        + " WHERE USERNAME = ? ORDER BY CREATED_AT DESC, ID DESC"
                        + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                user, page * size, size);

        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("ID"));
            item.put("title", row.get("TITLE"));
            item.put("content", row.get("CONTENT"));
            item.put("link", row.get("LINK"));
            item.put("readFlag", row.get("READ_FLAG"));
            item.put("createdAt", row.get("CREATED_AT"));
            items.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", items);
        result.put("page", page);
        result.put("size", size);
        result.put("totalElements", totalElements);
        result.put("totalPages", size == 0 ? 0 : (totalElements + size - 1) / size);
        return result;
    }

    public long unreadCount(String username) {
        Long count = controlJdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM NOTIFICATION WHERE USERNAME = ? AND READ_FLAG = 'N'",
                Long.class, user(username));
        return count == null ? 0 : count;
    }

    public void markRead(String id, String username) {
        int updated = controlJdbcTemplate.update(
                "UPDATE NOTIFICATION SET READ_FLAG = 'Y' WHERE ID = ? AND USERNAME = ?",
                id, user(username));
        if (updated == 0) {
            // Same answer for "missing" and "belongs to someone else".
            throw new ApiException(ErrorCode.INVALID_REQUEST, "通知不存在或不属于当前用户: " + id);
        }
    }

    public int markAllRead(String username) {
        return controlJdbcTemplate.update(
                "UPDATE NOTIFICATION SET READ_FLAG = 'Y' WHERE USERNAME = ? AND READ_FLAG = 'N'",
                user(username));
    }

    private String user(String username) {
        if (!StringUtils.hasText(username)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "username is required");
        }
        return username.trim().toUpperCase();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
