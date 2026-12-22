package com.pawprint.archive.data;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;

/**
 * Android 17（API 37）起，访问 10.0.2.2 这类"本地网络地址"需要运行时权限
 * ACCESS_LOCAL_NETWORK，否则 socket 会直接超时（不报错、静默丢弃）。
 *
 * 边界：低版本系统一律视为已授权，只有 API 37+ 才真正申请。
 */
public final class LocalNetworkPermission {

    public static final String PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK";
    public static final int REQUEST_CODE = 4101;

    private LocalNetworkPermission() {
    }

    /** 构建时用的 SDK 还没到 37 时，常量不存在，这里用数字保证能编译。 */
    private static boolean needsRuntimePermission() {
        return Build.VERSION.SDK_INT >= 37;
    }

    public static boolean isGranted(Activity activity) {
        if (!needsRuntimePermission()) {
            return true;
        }
        return activity.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestIfNeeded(Activity activity) {
        if (!isGranted(activity)) {
            ActivityCompat.requestPermissions(activity, new String[]{PERMISSION}, REQUEST_CODE);
        }
    }
}
