package com.example.ibmirestapi.ibmi;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.AS400Message;
import com.ibm.as400.access.ProgramCall;
import com.ibm.as400.access.ProgramParameter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Calls IBM i programs on a registered server.
 *
 * <p>This is deliberately not exposed by a controller yet: the whitelist and
 * audit trail must exist before an endpoint is added. Programs are checked
 * against {@link ProgramWhitelist}; only the program path is audited, never the
 * parameter values.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Jt400ProgramService {

    private static final int MAX_DETAIL = 500;

    private final IbmConnectionFactory ibmConnectionFactory;
    private final ProgramWhitelist programWhitelist;
    private final AuditService auditService;

    /**
     * Calls a program.
     *
     * @param serverId registry key of the server
     * @param programPath IBM i program path, must match {@code app.programs.allowed}
     * @param parameters program parameters, may be {@code null}
     */
    public void call(String serverId, String programPath, List<ProgramParameter> parameters) {
        if (!programWhitelist.isAllowed(programPath)) {
            throw new ApiException(ErrorCode.FORBIDDEN,
                    "Program is not allowed: " + programPath);
        }
        AS400 system = ibmConnectionFactory.open(serverId);
        try {
            recordAudit("JT400_PROGRAM", serverId, programPath);
            Jt400Call.call("program.call", serverId, () -> {
                try {
                    ProgramParameter[] array = parameters == null
                            ? new ProgramParameter[0]
                            : parameters.toArray(new ProgramParameter[0]);
                    ProgramCall call = new ProgramCall(system, programPath, array);
                    if (!call.run()) {
                        throw new ApiException(ErrorCode.IBM_I_ERROR,
                                messageText(call.getMessageList()));
                    }
                    return null;
                } catch (ApiException e) {
                    throw e;
                } catch (Exception e) {
                    if (e instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                    throw new ApiException(ErrorCode.IBM_I_ERROR,
                            "Program call failed: " + e.getMessage(), e);
                }
            });
        } finally {
            system.disconnectAllServices();
        }
    }

    private void recordAudit(String eventType, String serverId, String detail) {
        AuditEvent event = new AuditEvent();
        event.setEventType(eventType);
        event.setServerId(serverId);
        event.setToolName("program");
        event.setDetail(detail != null && detail.length() > MAX_DETAIL
                ? detail.substring(0, MAX_DETAIL) : detail);
        auditService.record(event);
        log.info("audit {} server={} program={}", eventType.toLowerCase(Locale.ROOT),
                serverId, detail);
    }

    private String messageText(AS400Message[] messages) {
        if (messages == null || messages.length == 0) {
            return "Program call failed";
        }
        AS400Message first = messages[0];
        String id = first.getID() == null ? "" : first.getID() + ": ";
        return id + first.getText();
    }
}
