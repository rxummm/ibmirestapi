package com.example.ibmirestapi.web;

import com.example.ibmirestapi.audit.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

@RestController
@RequestMapping("/api/v1/admin/audit")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('SCOPE_ibmi.admin')")
public class AdminAuditController {

    private static final String CSV_HEADER =
            "ID,EVENT_TIME,EVENT_TYPE,CLIENT_ID,SERVER_ID,METHOD,URI,STATUS,TRACE_ID,TOOL_NAME,DETAIL,DURATION_MS";
    private static final List<String> CSV_COLUMNS = List.of(
            "ID", "EVENT_TIME", "EVENT_TYPE", "CLIENT_ID", "SERVER_ID",
            "METHOD", "URI", "STATUS", "TRACE_ID", "TOOL_NAME", "DETAIL", "DURATION_MS");

    private final AuditService auditService;

    @GetMapping
    public ApiResponse<Map<String, Object>> audit(
            @RequestParam(required = false) String client,
            @RequestParam(required = false) String server,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String traceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(auditService.query(client, server, status, traceId, page, size));
    }

    @GetMapping(value = "/trace/{traceId}")
    public ApiResponse<List<Map<String, Object>>> trace(@PathVariable String traceId) {
        return ApiResponse.ok(auditService.trace(traceId));
    }

    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String client,
            @RequestParam(required = false) String server,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String traceId) {
        AuditService.ExportResult export = auditService.export(client, server, status, traceId);
        List<Map<String, Object>> rows = export.getRows();

        StringBuilder csv = new StringBuilder(CSV_HEADER).append('\n');
        for (Map<String, Object> row : rows) {
            StringJoiner line = new StringJoiner(",");
            for (String column : CSV_COLUMNS) {
                line.add(csvValue(row.get(column)));
            }
            csv.append(line).append('\n');
        }

        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-export.csv\"")
                .header("X-Audit-Truncated", Boolean.toString(export.isTruncated()))
                .header("X-Audit-Total", Long.toString(export.getTotal()))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private String csvValue(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }
}
