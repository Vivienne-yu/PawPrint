package com.pawprint.archive;

import android.app.Application;

import com.pawprint.archive.service.NotificationHelper;

/**
 * 应用入口。
 *
 * 边界：本类只负责进程级初始化。
 * 后续里程碑的通知渠道初始化、全局配置一律挂在这里，不向 Activity / Fragment 里塞单例。
 */
public class PawPrintApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.ensureChannel(this);
    }
}
