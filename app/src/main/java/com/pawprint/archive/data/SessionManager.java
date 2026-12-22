package com.pawprint.archive.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 本地会话：只存"当前这台设备是谁登录着"。
 *
 * 边界：
 * - 这里只存令牌和三个展示字段，不存密码、不存业务数据；
 * - 令牌失效由服务端判定，本类不做任何校验；
 * - 退出登录时必须调用 clear()，否则下次启动会误以为还登录着。
 */
public class SessionManager {

    private static final String PREF_NAME = "pawprint_session";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_NICKNAME = "nickname";

    private final SharedPreferences prefs;

    public SessionManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void save(String token, long userId, String username, String nickname) {
        prefs.edit()
                .putString(KEY_TOKEN, token)
                .putLong(KEY_USER_ID, userId)
                .putString(KEY_USERNAME, username)
                .putString(KEY_NICKNAME, nickname)
                .apply();
    }

    public boolean isLoggedIn() {
        String token = token();
        return token != null && !token.isEmpty();
    }

    public String token() {
        return prefs.getString(KEY_TOKEN, "");
    }

    public long userId() {
        return prefs.getLong(KEY_USER_ID, -1L);
    }

    public String username() {
        return prefs.getString(KEY_USERNAME, "");
    }

    public String nickname() {
        String nickname = prefs.getString(KEY_NICKNAME, "");
        return (nickname == null || nickname.isEmpty()) ? username() : nickname;
    }

    public void clear() {
        prefs.edit().clear().apply();
    }
}
