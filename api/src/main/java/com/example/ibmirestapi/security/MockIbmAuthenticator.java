package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.AuthProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development/test implementation. Passwords are kept in memory and can be
 * changed, so flows can be exercised without an IBM i system.
 */
@Component
@ConditionalOnProperty(prefix = "app.auth", name = "mock", havingValue = "true", matchIfMissing = true)
public class MockIbmAuthenticator implements IbmAuthenticator {

    private final Map<String, String> passwords = new ConcurrentHashMap<>();

    public MockIbmAuthenticator(AuthProperties properties) {
        if (properties.getMockUsers() != null) {
            properties.getMockUsers().forEach((user, password) -> passwords.put(user.toUpperCase(), password));
        }
    }

    @Override
    public void authenticate(String serverId, String user, char[] password) {
        verify(user, password);
    }

    @Override
    public void changePassword(String serverId, String user, char[] currentPassword, char[] newPassword) {
        verify(user, currentPassword);
        validateNew(newPassword);
        passwords.put(user.toUpperCase(), new String(newPassword));
    }

    @Override
    public void resetPassword(String serverId, String user, char[] newPassword) {
        validateNew(newPassword);
        passwords.put(user.toUpperCase(), new String(newPassword));
    }

    private void verify(String user, char[] password) {
        String stored = passwords.get(user.toUpperCase());
        if (stored == null || password == null || !stored.equals(new String(password))) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "用户名或密码不正确");
        }
    }

    private void validateNew(char[] newPassword) {
        if (newPassword == null || newPassword.length < 4) {
            throw new ApiException(ErrorCode.PASSWORD_POLICY_VIOLATION, "密码至少 4 位");
        }
    }
}
