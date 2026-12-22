package com.pawprint.archive.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 静态注册自定义广播接收器（对应教材 8.5.2 静态注册 + 自定义广播）。
 *
 * 作用：接收 ReminderService 发出的「提醒已触发」自定义广播，通知已打开的界面刷新列表。
 */
public class ReminderReceiver extends BroadcastReceiver {

    public static final String ACTION_REMINDER_TRIGGERED =
            "com.pawprint.archive.ACTION_REMINDER_TRIGGERED";
    public static final String EXTRA_TRIGGERED_COUNT = "extra_triggered_count";
    public static final String EXTRA_LAST_TITLE = "extra_last_title";

    public interface OnReminderTriggeredListener {
        void onReminderTriggered(int count, String lastTitle);
    }

    private static final Set<OnReminderTriggeredListener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void addListener(OnReminderTriggeredListener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(OnReminderTriggeredListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_REMINDER_TRIGGERED.equals(intent.getAction())) {
            return;
        }
        int count = intent.getIntExtra(EXTRA_TRIGGERED_COUNT, 0);
        String lastTitle = intent.getStringExtra(EXTRA_LAST_TITLE);
        MAIN.post(() -> {
            for (OnReminderTriggeredListener listener : LISTENERS) {
                listener.onReminderTriggered(count, lastTitle);
            }
        });
    }
}
