package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AdminProperties;
import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.AS400Message;
import com.ibm.as400.access.AS400Text;
import com.ibm.as400.access.ProgramCall;
import com.ibm.as400.access.ProgramParameter;
import com.ibm.as400.access.User;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;

/**
 * Real IBM i implementation using jt400.
 *
 * <p>Password changes call the QSYCHGPW API:
 * user id (10A), current password (variable), new password (variable),
 * error code, then optional lengths/CCSIDs.
 *
 * <p>Admin resets pass "*NOPWD" as the current password, which requires the
 * connection account to have *SECADM, *OBJMGT and *USE authority on the
 * target profile.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.auth", name = "mock", havingValue = "false")
public class Jt400IbmAuthenticator implements IbmAuthenticator {

    private static final String QSYCHGPW = "/QSYS.LIB/QSYCHGPW.PGM";
    private static final String NO_PASSWORD = "*NOPWD";

    private final ServerProperties serverProperties;
    private final AdminProperties adminProperties;

    @Override
    public void authenticate(String serverId, String user, char[] password) {
        AS400 system = connect(serverId, user, password);
        try {
            checkAuthentication(system);
        } finally {
            system.disconnectAllServices();
        }
    }

    @Override
    public void changePassword(String serverId, String user, char[] currentPassword, char[] newPassword) {
        AS400 system = connect(serverId, user, currentPassword);
        try {
            checkAuthentication(system);
            callChangePassword(system, user, new String(currentPassword), new String(newPassword));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确", e);
        } finally {
            system.disconnectAllServices();
        }
    }

    @Override
    public void resetPassword(String serverId, String user, char[] newPassword) {
        ServerProperties.ServerDef server = requireServer(serverId);
        AdminProperties.ResetAccount account = adminProperties.getResetAccounts().get(serverId);
        if (account == null || account.getUsername() == null || account.getUsername().isBlank()) {
            throw new ApiException(ErrorCode.RESET_NOT_ALLOWED,
                    "No reset account configured for server " + serverId);
        }

        AS400 system = new AS400(server.getHost(), account.getUsername(), account.getPassword());
        try {
            if (!system.authenticate()) {
                throw new ApiException(ErrorCode.RESET_NOT_ALLOWED, "Reset account could not sign on");
            }

            User target = new User(system, user.toUpperCase());
            if (target.hasSpecialAuthority(User.SPECIAL_AUTHORITY_SECURITY_ADMINISTRATOR)
                    && !adminProperties.isAllowPrivilegedTargetReset()) {
                throw new ApiException(ErrorCode.RESET_NOT_ALLOWED,
                        "Target profile has *SECADM; privileged reset is disabled");
            }

            callChangePassword(system, user, NO_PASSWORD, new String(newPassword));
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Password reset failed: " + e.getMessage(), e);
        } finally {
            system.disconnectAllServices();
        }
    }

    private void checkAuthentication(AS400 system) {
        try {
            if (!system.authenticate()) {
                throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确", e);
        }
    }

    private AS400 connect(String serverId, String user, char[] password) {
        ServerProperties.ServerDef server = requireServer(serverId);
        if (server.getHost() == null || server.getHost().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Server " + serverId + " has no host configured");
        }
        return new AS400(server.getHost(), user, new String(password));
    }

    private ServerProperties.ServerDef requireServer(String serverId) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }
        return server;
    }

    private void callChangePassword(AS400 system, String user, String currentPassword, String newPassword)
            throws Exception {
        int ccsid = system.getCcsid();
        byte[] userBytes = new AS400Text(10, ccsid).toBytes(user.toUpperCase());
        byte[] currentBytes = passwordBytes(currentPassword, ccsid);
        byte[] newBytes = passwordBytes(newPassword, ccsid);
        byte[] errorCode = new byte[16];
        ByteBuffer.wrap(errorCode).putInt(16);

        ProgramParameter[] parameters = new ProgramParameter[] {
                new ProgramParameter(userBytes),
                new ProgramParameter(currentBytes),
                new ProgramParameter(newBytes),
                new ProgramParameter(errorCode),
                new ProgramParameter(binary(currentBytes.length)),
                new ProgramParameter(binary(ccsid)),
                new ProgramParameter(binary(newBytes.length)),
                new ProgramParameter(binary(ccsid))
        };

        ProgramCall call = new ProgramCall(system, QSYCHGPW, parameters);
        if (!call.run()) {
            throw mapMessages(call.getMessageList());
        }
    }

    private byte[] passwordBytes(String password, int ccsid) {
        int length = Math.max(10, password.length());
        return new AS400Text(length, ccsid).toBytes(password);
    }

    private byte[] binary(int value) {
        return ByteBuffer.allocate(4).putInt(value).array();
    }

    private ApiException mapMessages(AS400Message[] messages) {
        if (messages == null || messages.length == 0) {
            return new ApiException(ErrorCode.IBM_I_ERROR, "Password change failed");
        }
        AS400Message message = messages[0];
        String id = message.getID() == null ? "" : message.getID();
        String text = message.getText();

        if (id.startsWith("CPF22C")) {
            return new ApiException(ErrorCode.PASSWORD_POLICY_VIOLATION, id + ": " + text);
        }
        if (id.startsWith("CPF22F") || id.startsWith("CPF22E")) {
            // Do not reveal whether the profile exists.
            return new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }
        return new ApiException(ErrorCode.IBM_I_ERROR, id + ": " + text);
    }
}
