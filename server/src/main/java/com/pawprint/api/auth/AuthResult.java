package com.pawprint.api.auth;

/**
 * 登录 / 注册成功后的返回体：令牌 + 用户要展示的信息。
 * 不包含密码哈希。
 */
public class AuthResult {

    private final String token;
    private final long userId;
    private final String username;
    private final String nickname;

    public AuthResult(String token, long userId, String username, String nickname) {
        this.token = token;
        this.userId = userId;
        this.username = username;
        this.nickname = nickname;
    }

    public String getToken() {
        return token;
    }

    public long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getNickname() {
        return nickname;
    }
}
