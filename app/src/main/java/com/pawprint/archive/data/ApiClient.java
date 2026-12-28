package com.pawprint.archive.data;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 极简 HTTP 客户端：只用 HttpURLConnection + 系统自带 org.json，
 * 不引第三方网络库，答辩时能一行一行讲清楚请求是怎么发的。
 *
 * 边界：
 * - 只认后端的 {code, message, data} 结构，别的结构一律当失败；
 * - 所有网络请求都在单线程池里跑，回调切回主线程，调用方不用自己开线程；
 * - 连不上服务器（后端没启动）统一给一句人话，不把异常堆栈丢给用户。
 */
public final class ApiClient {

    /** 10.0.2.2 是 Android 模拟器访问宿主机 localhost 的固定地址。 */
    public static final String BASE_URL = "http://10.0.2.2:8090/api";

    public static final int CODE_OK = 0;
    public static final int CODE_NETWORK = -1;

    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ApiClient() {
    }

    /** 回调一定在主线程。 */
    public interface Callback {
        void onResult(Result result);
    }

    public static class Result {
        public final int code;
        public final String message;
        public final JSONObject data;

        public Result(int code, String message, JSONObject data) {
            this.code = code;
            this.message = message;
            this.data = data;
        }

        public boolean isOk() {
            return code == CODE_OK;
        }

        public String str(String key, String fallback) {
            if (data == null || data.isNull(key)) {
                return fallback;
            }
            return data.optString(key, fallback);
        }

        public long num(String key, long fallback) {
            if (data == null) {
                return fallback;
            }
            return data.optLong(key, fallback);
        }

        public static Result networkError(String message) {
            return new Result(CODE_NETWORK, message, null);
        }
    }

    public static void post(String path, JSONObject body, String token, Callback callback) {
        request("POST", path, body, token, callback);
    }

    public static void get(String path, String token, Callback callback) {
        request("GET", path, null, token, callback);
    }

    /** 供后台线程（DbExecutor）同步调用的 POST 方法。 */
    public static Result postSync(String path, JSONObject body, String token) {
        return execute("POST", path, body, token);
    }

    /** 供后台线程（DbExecutor）同步调用的 GET 方法。 */
    public static Result getSync(String path, String token) {
        return execute("GET", path, null, token);
    }

    /** 供后台线程下载共享宠物图片字节流。 */
    public static byte[] downloadBytesSync(String path, String token) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(12000);
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (conn.getResponseCode() != 200) {
                return null;
            }
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void request(String method, String path, JSONObject body, String token, Callback callback) {
        POOL.execute(() -> {
            Result result = execute(method, path, body, token);
            MAIN.post(() -> callback.onResult(result));
        });
    }

    private static Result execute(String method, String path, JSONObject body, String token) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Accept", "application/json");
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }

            if (body != null) {
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(payload.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                    os.flush();
                }
            }

            int httpCode = conn.getResponseCode();
            InputStream stream = httpCode >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = readAll(stream);
            if (text.isEmpty()) {
                return Result.networkError("服务器没有返回内容（HTTP " + httpCode + "）");
            }

            JSONObject json = new JSONObject(text);
            return new Result(json.optInt("code", CODE_NETWORK),
                    json.optString("message", ""),
                    json.optJSONObject("data"));
        } catch (Exception e) {
            android.util.Log.e("ApiClient", "请求失败 " + method + " " + path, e);
            String reason = e.getClass().getSimpleName();
            if (e.getMessage() != null && !e.getMessage().isEmpty()) {
                reason = reason + ": " + e.getMessage();
            }
            return Result.networkError("连不上服务器（" + reason + "），确认后端已在 8090 端口启动");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
