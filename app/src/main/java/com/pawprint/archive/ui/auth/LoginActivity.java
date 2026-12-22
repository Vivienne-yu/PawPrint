package com.pawprint.archive.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.pawprint.archive.R;
import com.pawprint.archive.data.ApiClient;
import com.pawprint.archive.data.LocalNetworkPermission;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.databinding.ActivityLoginBinding;

import org.json.JSONObject;

/**
 * 登录 / 注册（同一页，切模式）。
 *
 * 边界：
 * - 只做「收集输入 → 调接口 → 保存会话 → 关页」这一条线；
 * - 不在本页做任何档案相关业务，登录成功后只回传 RESULT_OK，由调用方自己刷新；
 * - 密码只在内存里停留一次请求的时间，不写 SharedPreferences、不打日志。
 */
public class LoginActivity extends AppCompatActivity {

    public static final String EXTRA_FROM = "extra_from";

    private enum Mode { LOGIN, REGISTER }

    private ActivityLoginBinding binding;
    private SessionManager session;
    private Mode mode = Mode.LOGIN;
    private boolean working = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        session = new SessionManager(this);
        LocalNetworkPermission.requestIfNeeded(this);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnSubmit.setOnClickListener(v -> submit());
        binding.txtSwitchMode.setOnClickListener(v -> toggleMode());
        binding.inputPassword.setOnEditorActionListener((v, actionId, event) -> {
            // 登录模式回车即提交；注册模式回车先跳到昵称框，别偷偷提交
            if (mode == Mode.LOGIN) {
                submit();
                return true;
            }
            binding.inputNickname.requestFocus();
            return true;
        });
        binding.inputNickname.setOnEditorActionListener((v, actionId, event) -> {
            submit();
            return true;
        });

        renderMode();
    }

    private void toggleMode() {
        if (working) {
            return;
        }
        mode = (mode == Mode.LOGIN) ? Mode.REGISTER : Mode.LOGIN;
        hideError();
        renderMode();
    }

    private void renderMode() {
        boolean register = mode == Mode.REGISTER;
        binding.txtTitle.setText(register ? R.string.login_title_register : R.string.login_title_login);
        binding.txtSubtitle.setText(register ? R.string.login_subtitle_register : R.string.login_subtitle_login);
        binding.btnSubmit.setText(register ? R.string.login_action_register : R.string.login_action_login);
        binding.txtSwitchMode.setText(register ? R.string.login_switch_to_login : R.string.login_switch_to_register);
        binding.boxNickname.setVisibility(register ? View.VISIBLE : View.GONE);
        binding.inputPassword.setImeOptions(register
                ? android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
                : android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    }

    private void submit() {
        if (working) {
            return;
        }
        clearFieldErrors();

        String username = text(binding.inputUsername.getText());
        String password = text(binding.inputPassword.getText());
        String nickname = text(binding.inputNickname.getText());

        if (TextUtils.isEmpty(username) || TextUtils.isEmpty(password)) {
            showError(getString(R.string.login_error_empty));
            return;
        }

        JSONObject body = new JSONObject();
        try {
            body.put("username", username);
            body.put("password", password);
            if (mode == Mode.REGISTER && !TextUtils.isEmpty(nickname)) {
                body.put("nickname", nickname);
            }
        } catch (Exception ignored) {
            showError("输入内容有问题，检查一下");
            return;
        }

        setWorking(true);
        String path = (mode == Mode.REGISTER) ? "/auth/register" : "/auth/login";
        ApiClient.post(path, body, session.token(), result -> {
            setWorking(false);
            if (!result.isOk()) {
                showError(result.message);
                return;
            }
            String token = result.str("token", "");
            String name = result.str("username", username);
            String displayName = result.str("nickname", name);
            if (TextUtils.isEmpty(token)) {
                showError("服务器没有返回登录凭证，请重试");
                return;
            }
            session.save(token, result.num("userId", -1), name, displayName);

            int tip = (mode == Mode.REGISTER)
                    ? R.string.login_register_done
                    : R.string.login_welcome_back;
            Toast.makeText(this, getString(tip, displayName), Toast.LENGTH_SHORT).show();

            setResult(RESULT_OK, new Intent());
            finish();
        });
    }

    private void setWorking(boolean value) {
        working = value;
        binding.btnSubmit.setEnabled(!value);
        binding.btnSubmit.setText(value
                ? R.string.login_working
                : (mode == Mode.REGISTER ? R.string.login_action_register : R.string.login_action_login));
        binding.inputUsername.setEnabled(!value);
        binding.inputPassword.setEnabled(!value);
        binding.inputNickname.setEnabled(!value);
    }

    private void showError(String message) {
        binding.txtError.setText(message == null ? "" : message);
        binding.txtError.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.txtError.setVisibility(View.GONE);
    }

    private void clearFieldErrors() {
        binding.boxUsername.setError(null);
        binding.boxPassword.setError(null);
        binding.boxNickname.setError(null);
        hideError();
    }

    private static String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
