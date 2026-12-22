package com.pawprint.api.auth;

import com.pawprint.api.common.BizException;
import com.pawprint.api.user.User;
import com.pawprint.api.user.UserDao;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 账号业务：注册、登录、令牌校验、退出。
 * 令牌有效期 30 天；每次登录发新令牌，退出只作废当前令牌（多设备互不影响）。
 */
@Service
public class AuthService {

    private static final int TOKEN_VALID_DAYS = 30;

    private final UserDao userDao;
    private final TokenDao tokenDao;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AuthService(UserDao userDao, TokenDao tokenDao) {
        this.userDao = userDao;
        this.tokenDao = tokenDao;
    }

    public AuthResult register(String username, String password, String nickname) {
        String name = username.trim();
        if (userDao.existsByUsername(name)) {
            throw BizException.conflict("这个用户名已经被占用了，换一个试试");
        }
        String displayName = (nickname == null || nickname.isBlank()) ? name : nickname.trim();
        long userId = userDao.insert(name, passwordEncoder.encode(password), displayName);
        if (userId <= 0) {
            throw new BizException(500, "注册没有成功，请稍后再试");
        }
        return issueToken(userId, name, displayName);
    }

    public AuthResult login(String username, String password) {
        String name = username.trim();
        User user = userDao.findByUsername(name);
        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            // 不区分"用户不存在"和"密码错"，避免被试探账号
            throw BizException.unauthorized("用户名或密码不对");
        }
        return issueToken(user.getId(), user.getUsername(), user.getNickname());
    }

    /** 校验令牌并返回用户；失败抛 401 */
    public User requireUser(String token) {
        if (token == null || token.isBlank()) {
            throw BizException.unauthorized("请先登录");
        }
        Long userId = tokenDao.findUserId(token);
        if (userId == null) {
            throw BizException.unauthorized("登录已过期，请重新登录");
        }
        User user = userDao.findById(userId);
        if (user == null) {
            throw BizException.unauthorized("账号不存在，请重新登录");
        }
        return user;
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            tokenDao.delete(token);
        }
    }

    private AuthResult issueToken(long userId, String username, String nickname) {
        tokenDao.deleteExpired();
        String token = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now();
        tokenDao.insert(token, userId, now, now.plusDays(TOKEN_VALID_DAYS));
        return new AuthResult(token, userId, username, nickname);
    }
}
