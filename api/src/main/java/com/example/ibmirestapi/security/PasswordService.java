package com.example.ibmirestapi.security;

import com.example.ibmirestapi.config.ServerProperties;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import com.example.ibmirestapi.web.dto.PasswordResetRequest;
import com.example.ibmirestapi.web.dto.SelfPasswordChangeRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordService {

    private static final Set<String> PROTECTED_PROFILES = Set.of(
            "QSECOFR", "QSYS", "QSYSOPR", "QSERVICE", "QSRVBAS", "QSRVAGT",
            "QDIRSRV", "QNETSPLF", "QDFTOWN", "QTMTART", "QTCP");

    private final ServerProperties serverProperties;
    private final IbmAuthenticator ibmAuthenticator;
    private final AttemptLimiter attemptLimiter;

    /**
     * ibmiops flow: a user changes their own password with the current password.
     */
    public void changeOwnPassword(SelfPasswordChangeRequest request, Jwt serviceJwt) {
        requireServer(request.getServerId());
        requireServerInToken(serviceJwt, request.getServerId());
        validateNewPassword(request.getNewPassword(), request.getConfirmPassword());

        String user = normalize(request.getUsername());
        String key = "pwd:" + request.getServerId() + ":" + user;
        attemptLimiter.check(key);
        try {
            ibmAuthenticator.changePassword(
                    request.getServerId(), user, request.getCurrentPassword(), request.getNewPassword());
        } catch (ApiException e) {
            attemptLimiter.recordFailure(key);
            log.warn("audit self-password-change user={} server={} result=failure code={}",
                    user, request.getServerId(), e.getErrorCode().getCode());
            throw e;
        }
        attemptLimiter.reset(key);
        log.info("audit self-password-change user={} server={} result=success", user, request.getServerId());
    }

    /**
     * web/ admin flow: an administrator resets another user's password.
     */
    public void resetPassword(String serverId, String targetUser, PasswordResetRequest request, Jwt adminJwt) {
        requireServer(serverId);
        List<String> allowed = adminJwt.getClaimAsStringList("servers");
        if (allowed == null || !allowed.contains(serverId)) {
            throw new ApiException(ErrorCode.RESET_NOT_ALLOWED, "无权管理服务器 " + serverId);
        }

        String target = normalize(targetUser);
        String admin = adminJwt.getSubject();
        if (target.equalsIgnoreCase(admin)) {
            throw new ApiException(ErrorCode.RESET_NOT_ALLOWED, "修改自己的密码请使用 ibmiops 的改密页面");
        }
        if (isProtected(target)) {
            throw new ApiException(ErrorCode.RESET_NOT_ALLOWED, "受保护的 profile：" + target);
        }
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "必须填写原因/工单号");
        }
        validateNewPassword(request.getNewPassword(), request.getConfirmPassword());

        String key = "reset:" + serverId + ":" + target;
        attemptLimiter.check(key);
        try {
            ibmAuthenticator.resetPassword(serverId, target, request.getNewPassword());
        } catch (ApiException e) {
            attemptLimiter.recordFailure(key);
            log.warn("audit admin-password-reset admin={} server={} target={} reason={} result=failure code={}",
                    admin, serverId, target, request.getReason(), e.getErrorCode().getCode());
            throw e;
        }
        attemptLimiter.reset(key);
        log.info("audit admin-password-reset admin={} server={} target={} reason={} result=success",
                admin, serverId, target, request.getReason());
    }

    private void validateNewPassword(char[] newPassword, char[] confirmPassword) {
        if (newPassword == null || newPassword.length == 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "新密码不能为空");
        }
        if (confirmPassword == null || !java.util.Arrays.equals(newPassword, confirmPassword)) {
            throw new ApiException(ErrorCode.PASSWORD_MISMATCH, "两次输入的新密码不一致");
        }
    }

    private boolean isProtected(String user) {
        String upper = user.toUpperCase();
        return PROTECTED_PROFILES.contains(upper) || upper.startsWith("QSRV");
    }

    private void requireServer(String serverId) {
        if (serverId == null || serverProperties.getServers().get(serverId) == null) {
            throw new ApiException(ErrorCode.SERVER_NOT_FOUND, "Unknown server: " + serverId);
        }
    }

    private void requireServerInToken(Jwt jwt, String serverId) {
        List<String> servers = jwt.getClaimAsStringList("servers");
        if (servers == null || !servers.contains(serverId)) {
            throw new ApiException(ErrorCode.SERVER_FORBIDDEN, "无权访问服务器 " + serverId);
        }
    }

    private String normalize(String user) {
        if (user == null || user.trim().isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "用户名不能为空");
        }
        return user.trim().toUpperCase();
    }
}
