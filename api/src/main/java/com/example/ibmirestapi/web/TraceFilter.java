package com.example.ibmirestapi.web;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceFilter extends OncePerRequestFilter {

    /** Request attribute carrying the validated MCP tool name of the call. */
    public static final String MCP_TOOL_ATTRIBUTE = "mcpTool";
    public static final String MCP_TOOL_MDC_KEY = "mcpTool";
    public static final String MCP_TOOL_HEADER = "X-MCP-Tool";

    /** Tool names come from the MCP client, so only a conservative alphabet is accepted. */
    private static final Pattern MCP_TOOL_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,40}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String traceId = request.getHeader("X-Trace-Id");
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        }
        MDC.put("traceId", traceId);
        MDC.put("path", request.getRequestURI());
        String toolName = validToolName(request.getHeader(MCP_TOOL_HEADER));
        if (toolName != null) {
            request.setAttribute(MCP_TOOL_ATTRIBUTE, toolName);
            MDC.put(MCP_TOOL_MDC_KEY, toolName);
        }
        response.setHeader("X-Trace-Id", traceId);
        long start = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            // Keep traceId and expose the request duration as a structured field
            // for log collectors (the audit log stores the same value).
            MDC.put("durationMs", Long.toString(durationMs));
            try {
                if (request.getRequestURI().startsWith("/api/")) {
                    log.debug("request method={} uri={} status={} durationMs={}",
                            request.getMethod(), request.getRequestURI(), response.getStatus(), durationMs);
                }
            } finally {
                MDC.remove("durationMs");
                MDC.remove(MCP_TOOL_MDC_KEY);
                MDC.remove("traceId");
                MDC.remove("path");
                MDC.remove("client");
            }
        }
    }

    /**
     * @return the header value when it is a well-formed tool name, otherwise
     *         {@code null} so an invalid header is simply ignored.
     */
    private String validToolName(String header) {
        if (header == null) {
            return null;
        }
        return MCP_TOOL_PATTERN.matcher(header).matches() ? header : null;
    }
}
