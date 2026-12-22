package com.pawprint.api.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 登录令牌表。用随机串做令牌、落库保存，客户端只存令牌本身，
 * 服务端可以随时作废（退出登录），比 JWT 更适合课堂演示。
 */
@Repository
public class TokenDao {

    private final JdbcTemplate jdbc;

    public TokenDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(String token, long userId, LocalDateTime createdAt, LocalDateTime expiresAt) {
        jdbc.update("INSERT INTO auth_tokens (token, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
                token, userId, Timestamp.valueOf(createdAt), Timestamp.valueOf(expiresAt));
    }

    /** 返回令牌对应的用户 id；令牌不存在或已过期返回 null */
    public Long findUserId(String token) {
        List<Long> list = jdbc.query(
                "SELECT user_id FROM auth_tokens WHERE token = ? AND expires_at > ?",
                (rs, i) -> rs.getLong("user_id"),
                token, Timestamp.valueOf(LocalDateTime.now()));
        return list.isEmpty() ? null : list.get(0);
    }

    public void delete(String token) {
        jdbc.update("DELETE FROM auth_tokens WHERE token = ?", token);
    }

    public void deleteExpired() {
        jdbc.update("DELETE FROM auth_tokens WHERE expires_at <= ?", Timestamp.valueOf(LocalDateTime.now()));
    }
}
