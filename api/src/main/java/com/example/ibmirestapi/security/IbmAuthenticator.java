package com.example.ibmirestapi.security;

/**
 * Validates IBM i credentials and changes passwords.
 * Implementations: mock (development/tests) and jt400 (real IBM i).
 */
public interface IbmAuthenticator {

    void authenticate(String serverId, String user, char[] password);

    /**
     * Changes the password of the given user. The current password must be valid.
     */
    void changePassword(String serverId, String user, char[] currentPassword, char[] newPassword);

    /**
     * Resets the password of another user. Requires a *SECADM connection account.
     */
    void resetPassword(String serverId, String user, char[] newPassword);
}
