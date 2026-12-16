package com.example.ibmirestapi.ibmi;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.ibm.as400.access.AS400;
import com.ibm.as400.access.SecureAS400;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.beans.PropertyVetoException;
import java.util.function.Function;

/**
 * Single entry point for creating jt400 connections to a registered IBM i
 * server.
 *
 * <p>Credentials always come from the server registry
 * ({@code app.servers.*}) or the environment variables that back it; they are
 * never hard-coded here. Passwords are handed straight to jt400 and are never
 * logged.
 *
 * <p>Every system object is created with the jt400 password cache disabled, so
 * a password is not kept in a JVM-wide static cache after the connection is
 * closed. When the registry entry is {@code secure}, a {@link SecureAS400} is
 * created instead of a plain {@link AS400}: jt400 uses SSL for every service of
 * that connection (the client JVM truststore decides which certificates are
 * accepted).
 */
@Component
@RequiredArgsConstructor
public class IbmConnectionFactory {

    private final ServerProperties serverProperties;

    /**
     * Opens a connection with the service account of the registered server.
     * When the registry entry has no username, only the host is used.
     *
     * @param serverId registry key of the server
     * @return an unconnected jt400 system object
     */
    public AS400 open(String serverId) {
        ServerProperties.ServerDef server = requireServer(serverId);
        String host = requireHost(serverId, server);
        AS400 system;
        if (StringUtils.hasText(server.getUsername())) {
            system = server.isSecure()
                    ? new SecureAS400(host, server.getUsername(), server.getPassword())
                    : new AS400(host, server.getUsername(), server.getPassword());
        } else {
            system = server.isSecure() ? new SecureAS400(host) : new AS400(host);
        }
        return configure(system);
    }

    /**
     * Opens a one-off connection as the given user, for example to check the
     * user's own password.
     *
     * @param serverId registry key of the server
     * @param user IBM i profile name
     * @param password the user's password; never logged
     * @return an unconnected jt400 system object
     */
    public AS400 openAs(String serverId, String user, char[] password) {
        ServerProperties.ServerDef server = requireServer(serverId);
        String host = requireHost(serverId, server);
        return configure(server.isSecure()
                ? new SecureAS400(host, user, password)
                : new AS400(host, user, password));
    }

    /**
     * Opens a one-off connection with an explicit account, for example the
     * SECADM reset account configured in the admin properties.
     *
     * @param serverId registry key of the server
     * @param user IBM i profile name
     * @param password the account password; never logged
     * @return an unconnected jt400 system object
     */
    public AS400 openAs(String serverId, String user, String password) {
        ServerProperties.ServerDef server = requireServer(serverId);
        String host = requireHost(serverId, server);
        return configure(server.isSecure()
                ? new SecureAS400(host, user, password)
                : new AS400(host, user, password));
    }

    /**
     * Opens a connection, runs the action and always disconnects the services.
     * Prefer this over {@link #open(String)} when the connection is used locally.
     *
     * @param serverId registry key of the server
     * @param action work to run with the jt400 system object
     * @param <T> result type
     * @return the action result
     */
    public <T> T withConnection(String serverId, Function<AS400, T> action) {
        AS400 system = open(serverId);
        try {
            return action.apply(system);
        } finally {
            system.disconnectAllServices();
        }
    }

    private AS400 configure(AS400 system) {
        try {
            system.setUsePasswordCache(false);
        } catch (PropertyVetoException e) {
            // No listener vetoes this property in practice; fail loudly if one does.
            throw new IllegalStateException("Unable to disable the jt400 password cache", e);
        }
        return system;
    }

    private ServerProperties.ServerDef requireServer(String serverId) {
        ServerProperties.ServerDef server = serverProperties.getServers().get(serverId);
        if (server == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }
        return server;
    }

    private String requireHost(String serverId, ServerProperties.ServerDef server) {
        if (!StringUtils.hasText(server.getHost())) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "Server " + serverId + " has no host configured");
        }
        return server.getHost();
    }
}
