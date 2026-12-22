package com.pawprint.archive.service;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PermissionHelper;
import com.pawprint.archive.data.model.Reminder;
import com.pawprint.archive.ui.pet.PetDetailActivity;

/**
 * 系统通知管理（对应 TP23 NotificationChannel + PendingIntent）。
 *
 * 边界：
 * - Android 8.0+ 创建高优先级提醒渠道；
 * - Android 13+ 发送前检查 POST_NOTIFICATIONS，无权限时静默返回不崩溃；
 * - 点击通知通过 PendingIntent 直达对应宠物详情页 PetDetailActivity。
 */
public final class NotificationHelper {

    public static final String CHANNEL_ID = "pawprint_reminders";

    private NotificationHelper() {
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription(context.getString(R.string.notification_channel_desc));
        nm.createNotificationChannel(channel);
    }

    public static boolean showReminderNotification(Context context, Reminder reminder) {
        if (reminder == null || !PermissionHelper.hasNotificationPermission(context)) {
            return false;
        }
        ensureChannel(context);

        Intent detailIntent = new Intent(context, PetDetailActivity.class);
        detailIntent.putExtra(PetDetailActivity.EXTRA_PET_ID, reminder.petId);
        detailIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                (int) (reminder.id & 0x7FFFFFFF),
                detailIntent,
                flags
        );

        String petDisplay = TextUtils.isEmpty(reminder.petName)
                ? context.getString(R.string.app_name)
                : reminder.petName;
        String title = context.getString(R.string.notification_title_format, petDisplay);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(title)
                .setContentText(reminder.title)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        try {
            NotificationManagerCompat.from(context)
                    .notify((int) (10000 + (reminder.id & 0xFFFF)), builder.build());
            return true;
        } catch (SecurityException ignored) {
            return false;
        }
    }
}
