package com.sky.ferry.service.impl;

import com.sky.dto.FerryLoginDTO;
import com.sky.dto.FerryPasswordDTO;
import com.sky.dto.FerryProfileUpdateDTO;
import com.sky.dto.FerryRegistrationDTO;
import com.sky.dto.FerryStaffCreateDTO;
import com.sky.dto.FerryUserPageDTO;
import com.sky.dto.FerryUserUpdateDTO;
import com.sky.entity.FerryUser;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.mapper.FerryAccountMapper;
import com.sky.ferry.security.FerryTokens;
import com.sky.utils.CredentialUtil;
import com.sky.ferry.service.FerryAccountService;
import com.sky.result.PageResult;
import com.sky.vo.FerryLoginVO;
import com.sky.vo.FerryUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class FerryAccountServiceImpl implements FerryAccountService {
    private static final int MAX_LOGIN_FAILURES = 5;
    private static final int LOCK_MINUTES = 10;
    private static final Duration SESSION_TTL = Duration.ofHours(2);
    private static final Duration REMEMBERED_SESSION_TTL = Duration.ofDays(7);

    private final FerryAccountMapper accounts;
    private final FerryTokens tokens;

    @Override
    public long register(FerryRegistrationDTO input) {
        return createAccount(input, FerryRole.PASSENGER);
    }

    @Override
    public long createStaff(FerryStaffCreateDTO input) {
        FerryRole role = input.getRole();
        if (role != FerryRole.ADMIN && role != FerryRole.CLERK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择管理员或售票员角色");
        }
        return createAccount(input, role);
    }

    @Override
    public void bootstrapAdmin(FerryRegistrationDTO input) {
        if (accounts.hasEnabledAdmin()) {
            return;
        }
        try {
            createAccount(input, FerryRole.ADMIN);
        } catch (ResponseStatusException ex) {
            if (ex.getStatus() != HttpStatus.CONFLICT || !accounts.hasEnabledAdmin()) {
                throw ex;
            }
        }
    }

    private long createAccount(FerryRegistrationDTO input, FerryRole role) {
        FerryUser user = new FerryUser();
        user.setUsername(requiredText(input.getUsername(), "用户名", 64));
        user.setRealName(requiredText(input.getRealName(), "姓名", 64));
        user.setMobile(validMobile(input.getMobile()));
        user.setIdentityNo(validIdentityNo(input.getIdentityNo()));
        user.setRole(role);
        user.setPasswordHash(newPasswordHash(input.getPassword()));
        try {
            accounts.insertUser(user);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户名已存在");
        }
        return user.getId();
    }

    @Override
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public FerryLoginVO login(FerryLoginDTO input) {
        String username = requiredText(input.getUsername(), "用户名", 64);
        FerryUser user = accounts.lockByUsername(username);
        if (user == null) {
            throw invalidCredentials();
        }
        if (!user.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号已禁用");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime lockedUntil = user.getLockedUntil();
        if (lockedUntil != null && lockedUntil.isAfter(now)) {
            throw loginLocked();
        }
        if (!CredentialUtil.matchesPassword(input.getPassword(), user.getPasswordHash())) {
            int failures = lockedUntil == null ? user.getFailedAttempts() + 1 : 1;
            boolean locked = failures >= MAX_LOGIN_FAILURES;
            accounts.updateLoginFailures(user.getId(), failures, locked ? now.plusMinutes(LOCK_MINUTES) : null);
            throw locked ? loginLocked() : invalidCredentials();
        }

        if (user.getFailedAttempts() > 0 || lockedUntil != null) {
            accounts.updateLoginFailures(user.getId(), 0, null);
        }
        accounts.deleteExpiredSessions(user.getId());
        Duration ttl = input.isRememberMe() ? REMEMBERED_SESSION_TTL : SESSION_TTL;
        Instant expiresAt = Instant.ofEpochSecond(Instant.now().plus(ttl).getEpochSecond());
        String token = tokens.issue(user.getId(), expiresAt);
        accounts.insertSession(CredentialUtil.hashToken(token), user.getId(),
                LocalDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
        return new FerryLoginVO(user.getId(), user.getUsername(), user.getRealName(), user.getRole(),
                user.getRole().getLandingPath(), token, expiresAt);
    }

    @Override
    public FerryUserVO profile(long id) {
        FerryUserVO user = accounts.findProfile(id);
        if (user == null) {
            throw accountMissing();
        }
        return user;
    }

    @Override
    public PageResult<FerryUserVO> page(FerryUserPageDTO query) {
        if (query.getPage() < 1 || query.getPageSize() < 1 || query.getPageSize() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码须大于 0，且每页条数为 1 至 100");
        }
        long offset = ((long) query.getPage() - 1) * query.getPageSize();
        return new PageResult<>(accounts.countUsers(query), accounts.pageUsers(query, offset));
    }

    @Override
    @Transactional
    public void updateSelf(long id, FerryProfileUpdateDTO input) {
        saveProfile(lockUser(id), input);
    }

    @Override
    @Transactional
    public void updateUser(long id, FerryUserUpdateDTO input) {
        FerryUser user = lockUser(id);
        if (input.getIdentityNo() != null) {
            user.setIdentityNo(validIdentityNo(input.getIdentityNo()));
        }
        saveProfile(user, input);
    }

    private void saveProfile(FerryUser user, FerryProfileUpdateDTO input) {
        if (input.getRealName() != null) {
            user.setRealName(requiredText(input.getRealName(), "姓名", 64));
        }
        if (input.getMobile() != null) {
            user.setMobile(validMobile(input.getMobile()));
        }
        accounts.updateProfile(user);
    }

    @Override
    @Transactional
    public void changePassword(long id, FerryPasswordDTO input) {
        FerryUser user = lockUser(id);
        if (!CredentialUtil.matchesPassword(input.getCurrentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "原密码错误");
        }
        savePassword(id, input.getNewPassword());
    }

    @Override
    @Transactional
    public void resetPassword(long id, String newPassword) {
        lockUser(id);
        savePassword(id, newPassword);
    }

    private void savePassword(long id, String newPassword) {
        accounts.updatePassword(id, newPasswordHash(newPassword));
        accounts.deleteUserSessions(id);
    }

    @Override
    @Transactional
    public void setEnabled(long id, boolean enabled) {
        List<Long> enabledAdmins = enabled ? null : accounts.lockEnabledAdmins();
        FerryUser user = lockUser(id);
        if (user.isEnabled() == enabled) {
            return;
        }
        if (!enabled) {
            ensureAdminRemains(enabledAdmins, id);
            accounts.deleteUserSessions(id);
        }
        accounts.setEnabled(id, enabled);
    }

    @Override
    @Transactional
    public void deleteUser(long id) {
        List<Long> enabledAdmins = accounts.lockEnabledAdmins();
        lockUser(id);
        ensureAdminRemains(enabledAdmins, id);
        accounts.deleteUserSessions(id);
        accounts.deleteUser(id);
    }

    @Override
    public void logout(String tokenHash) {
        accounts.deleteSession(tokenHash);
    }

    @Override
    public FerryUserVO findSessionUser(String tokenHash) {
        return accounts.findSessionUser(tokenHash);
    }

    private FerryUser lockUser(long id) {
        FerryUser user = accounts.lockById(id);
        if (user == null) {
            throw accountMissing();
        }
        return user;
    }

    private void ensureAdminRemains(List<Long> enabledAdmins, long id) {
        if (enabledAdmins.size() == 1 && enabledAdmins.contains(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "必须保留至少一个启用的管理员");
        }
    }

    private static String requiredText(String value, String label, int maxLength) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty() || text.length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "长度须为 1 至 " + maxLength);
        }
        return text;
    }

    private static String validMobile(String value) {
        String mobile = value == null ? "" : value.trim();
        if (!mobile.matches("1[3-9][0-9]{9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入 11 位有效手机号");
        }
        return mobile;
    }

    private static String validIdentityNo(String value) {
        String identityNo = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!identityNo.matches("[0-9]{17}[0-9X]")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入 18 位身份证号");
        }
        return identityNo;
    }

    private static String newPasswordHash(String password) {
        if (password == null || password.trim().isEmpty() || password.length() < 8 || password.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码须为 8 至 128 个字符");
        }
        return CredentialUtil.hashPassword(password);
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
    }

    private static ResponseStatusException loginLocked() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "密码多次错误，账号锁定 10 分钟");
    }

    private static ResponseStatusException accountMissing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "账号不存在");
    }
}
