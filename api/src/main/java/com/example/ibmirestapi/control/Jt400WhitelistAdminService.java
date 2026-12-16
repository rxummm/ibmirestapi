package com.example.ibmirestapi.control;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.Jt400WhitelistRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Administration of the jt400 command/program allow-lists.
 *
 * <p>Every change is audited with the operator, the old value, the new value
 * and the remark. The store drops its 30-second cache after each write, so a
 * change applies immediately.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Jt400WhitelistAdminService {

    private static final int MAX_COMMAND_PATTERN = 200;
    private static final int MAX_PROGRAM_PATH = 300;
    private static final int MAX_REMARK = 255;
    private static final int MAX_CREATED_BY = 10;
    private static final int MAX_DETAIL = 500;

    private final Jt400WhitelistStore store;
    private final AuditService auditService;

    public List<Map<String, Object>> listCommands() {
        return store.commands();
    }

    public List<Map<String, Object>> listPrograms() {
        return store.programs();
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> addCommand(Jt400WhitelistRequest request, String admin) {
        String pattern = commandPattern(request == null ? null : request.getPattern());
        String remark = remark(request == null ? null : request.getRemark());
        if (store.commandExists(pattern)) {
            throw invalid("命令白名单已存在: " + pattern);
        }
        Map<String, Object> row = store.addCommand(pattern, remark, createdBy(admin));
        recordAudit("JT400_COMMAND_ADD", admin, null, pattern, remark);
        return row;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> deleteCommand(String id, String admin) {
        Map<String, Object> existing = store.findCommand(id);
        store.deleteCommand(id);
        recordAudit("JT400_COMMAND_DELETE", admin,
                text(existing.get("pattern")), null, text(existing.get("remark")));
        return Map.of("id", id, "deleted", true);
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> addProgram(Jt400WhitelistRequest request, String admin) {
        String path = programPath(request == null ? null : request.getProgramPath());
        String remark = remark(request == null ? null : request.getRemark());
        if (store.programExists(path)) {
            throw invalid("程序白名单已存在: " + path);
        }
        Map<String, Object> row = store.addProgram(path, remark, createdBy(admin));
        recordAudit("JT400_PROGRAM_ADD", admin, null, path, remark);
        return row;
    }

    @Transactional("controlTransactionManager")
    public Map<String, Object> deleteProgram(String id, String admin) {
        Map<String, Object> existing = store.findProgram(id);
        store.deleteProgram(id);
        recordAudit("JT400_PROGRAM_DELETE", admin,
                text(existing.get("programPath")), null, text(existing.get("remark")));
        return Map.of("id", id, "deleted", true);
    }

    private String commandPattern(String pattern) {
        if (pattern == null || pattern.isBlank()) {
            throw invalid("pattern 不能为空");
        }
        String value = pattern.trim().replaceAll("\\s+", " ");
        if (value.length() > MAX_COMMAND_PATTERN) {
            throw invalid("pattern 长度不能超过 " + MAX_COMMAND_PATTERN);
        }
        return value;
    }

    private String programPath(String path) {
        if (path == null || path.isBlank()) {
            throw invalid("programPath 不能为空");
        }
        String value = path.trim().replace('\\', '/');
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        if (value.length() > MAX_PROGRAM_PATH) {
            throw invalid("programPath 长度不能超过 " + MAX_PROGRAM_PATH);
        }
        return value;
    }

    private String remark(String remark) {
        if (remark == null) {
            return null;
        }
        String value = remark.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_REMARK) {
            throw invalid("remark 长度不能超过 " + MAX_REMARK);
        }
        return value;
    }

    private String createdBy(String admin) {
        return admin == null ? null
                : admin.length() > MAX_CREATED_BY ? admin.substring(0, MAX_CREATED_BY) : admin;
    }

    private void recordAudit(String eventType, String admin, String oldValue,
                             String newValue, String remark) {
        String detail = "admin=" + safe(admin) + " old=" + safe(oldValue)
                + " new=" + safe(newValue) + " remark=" + safe(remark);
        AuditEvent event = new AuditEvent();
        event.setEventType(eventType);
        event.setToolName("jt400-whitelist");
        event.setDetail(detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) : detail);
        auditService.record(event);
        log.info("audit {} {}", eventType.toLowerCase(Locale.ROOT), event.getDetail());
    }

    private String safe(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private ApiException invalid(String message) {
        return new ApiException(ErrorCode.INVALID_REQUEST, message);
    }
}
