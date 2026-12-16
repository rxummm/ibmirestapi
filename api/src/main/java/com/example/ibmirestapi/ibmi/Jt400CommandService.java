package com.example.ibmirestapi.ibmi;

import com.example.ibmirestapi.audit.AuditEvent;
import com.example.ibmirestapi.audit.AuditService;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.AS400Message;
import com.ibm.as400.access.CommandCall;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Runs CL commands on a registered server.
 *
 * <p>This is deliberately not exposed by a controller yet: the whitelist and
 * audit trail must exist before an endpoint is added. Commands are checked
 * against {@link CommandWhitelist}; only the command name is audited, never its
 * parameter values.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Jt400CommandService {

    private static final int MAX_DETAIL = 500;

    private final IbmConnectionFactory ibmConnectionFactory;
    private final CommandWhitelist commandWhitelist;
    private final AuditService auditService;

    /**
     * Runs a CL command.
     *
     * @param serverId registry key of the server
     * @param command full CL command; must match {@code app.commands.allowed}
     */
    public void run(String serverId, String command) {
        if (command == null || command.indexOf('\n') >= 0 || command.indexOf('\r') >= 0
                || command.indexOf('\0') >= 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Command must be a single line");
        }
        if (!commandWhitelist.isAllowed(command)) {
            throw new ApiException(ErrorCode.FORBIDDEN,
                    "Command is not allowed: " + commandWhitelist.commandName(command));
        }
        String commandName = commandWhitelist.commandName(command);
        AS400 system = ibmConnectionFactory.open(serverId);
        try {
            recordAudit("JT400_COMMAND", serverId, commandName);
            Jt400Call.call("command.run", serverId, () -> {
                try {
                    CommandCall call = new CommandCall(system, command);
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
                            "Command failed: " + e.getMessage(), e);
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
        event.setToolName("command");
        event.setDetail(detail != null && detail.length() > MAX_DETAIL
                ? detail.substring(0, MAX_DETAIL) : detail);
        auditService.record(event);
        log.info("audit {} server={} command={}", eventType.toLowerCase(Locale.ROOT),
                serverId, detail);
    }

    private String messageText(AS400Message[] messages) {
        if (messages == null || messages.length == 0) {
            return "Command failed";
        }
        AS400Message first = messages[0];
        String id = first.getID() == null ? "" : first.getID() + ": ";
        return id + first.getText();
    }
}
