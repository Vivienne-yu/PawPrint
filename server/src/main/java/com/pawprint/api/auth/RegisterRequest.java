package com.pawprint.api.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 注册请求体。校验直接写在字段上，错误信息就是给用户看的中文。
 */
public class RegisterRequest {

    @NotBlank(message = "请填写用户名")
    @Pattern(regexp = "^[\\u4e00-\\u9fa5a-zA-Z0-9_]{2,20}$", message = "用户名需 2-20 位，只能用中文、字母、数字或下划线")
    private String username;

    @NotBlank(message = "请填写密码")
    @Size(min = 6, max = 32, message = "密码需 6-32 位")
    private String password;

    @Size(max = 16, message = "昵称最多 16 个字")
    private String nickname;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }
}
