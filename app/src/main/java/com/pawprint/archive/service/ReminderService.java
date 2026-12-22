package com.pawprint.archive.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Reminder;
import com.pawprint.archive.receiver.ReminderReceiver;

import java.util.List;

/**
 * 宠物提醒检查后台服务（对应教材 8.1/8.2 Started Service 生命周期 + 8.3.2 本地绑定通信）。
 *
 * 运行策略（主动选择轻量轮询，不做常驻前台服务通知以减少打扰）：
 * - ACTION_CHECK_NOW：立即检查一次到期提醒，触发通知与自定义广播后自动 stopSelf()；
 * - ACTION_START_MONITOR：启动后每隔 10 秒轮询一次本地 SQLite，到点即发系统通知；
 * - ACTION_STOP_MONITOR：取消轮询并 stopSelf()，可通过 dumpsys activity services 验证生命周期；
 * - onBind() 返回 ReminderBinder，供 ReminderFragment 实时获取运行状态与检查次数。
 */
public class ReminderService extends Service {

    public static final String ACTION_CHECK_NOW = "com.pawprint.archive.action.CHECK_NOW";
    public static final String ACTION_START_MONITOR = "com.pawprint.archive.action.START_MONITOR";
    public static final String ACTION_STOP_MONITOR = "com.pawprint.archive.action.STOP_MONITOR";

    private static final long POLL_INTERVAL_MS = 10_000L;

    public interface StatusListener {
        void onStatusChanged(boolean monitoring, int checkCount, int triggeredCount, long lastCheckAt);
    }

    public class ReminderBinder extends Binder {
        public ReminderService getService() {
            return ReminderService.this;
        }
    }

    private final IBinder binder = new ReminderBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ReminderDao reminderDao;
    private SessionManager session;
    private StatusListener statusListener;

    private boolean monitoring = false;
    private int checkCount = 0;
    private int triggeredCount = 0;
    private long lastCheckAt = 0L;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!monitoring) {
                return;
            }
            checkDueReminders(false, -1);
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    public static void startMonitoring(Context context) {
        Intent intent = new Intent(context, ReminderService.class);
        intent.setAction(ACTION_START_MONITOR);
        context.startService(intent);
    }

    public static void triggerOneShotCheck(Context context) {
        Intent intent = new Intent(context, ReminderService.class);
        intent.setAction(ACTION_CHECK_NOW);
        context.startService(intent);
    }

    public static void stopMonitoring(Context context) {
        Intent intent = new Intent(context, ReminderService.class);
        intent.setAction(ACTION_STOP_MONITOR);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        reminderDao = new ReminderDao(this);
        session = new SessionManager(this);
        NotificationHelper.ensureChannel(this);
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_CHECK_NOW;
        if (ACTION_STOP_MONITOR.equals(action)) {
            monitoring = false;
            handler.removeCallbacks(pollTask);
            notifyListener();
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_START_MONITOR.equals(action)) {
            monitoring = true;
            handler.removeCallbacks(pollTask);
            checkDueReminders(false, -1);
            handler.postDelayed(pollTask, POLL_INTERVAL_MS);
            notifyListener();
            return START_NOT_STICKY;
        }

        // 默认单次检查模式：查完即 stopSelf，不常驻
        checkDueReminders(!monitoring, startId);
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        monitoring = false;
        handler.removeCallbacks(pollTask);
        notifyListener();
        statusListener = null;
        super.onDestroy();
    }

    public void setStatusListener(@Nullable StatusListener listener) {
        this.statusListener = listener;
        notifyListener();
    }

    public boolean isMonitoring() {
        return monitoring;
    }

    public int getCheckCount() {
        return checkCount;
    }

    public int getTriggeredCount() {
        return triggeredCount;
    }

    public long getLastCheckAt() {
        return lastCheckAt;
    }

    public void checkNowFromClient() {
        checkDueReminders(false, -1);
    }

    private void checkDueReminders(boolean stopAfterCheck, int startId) {
        if (!session.isLoggedIn()) {
            checkCount++;
            lastCheckAt = System.currentTimeMillis();
            notifyListener();
            if (stopAfterCheck && startId > 0) {
                stopSelf(startId);
            }
            return;
        }

        long ownerId = session.userId();
        long now = System.currentTimeMillis();
        DbExecutor.run(() -> {
            List<Reminder> dueList = reminderDao.queryDueReminders(ownerId, now);
            int fired = 0;
            String lastTitle = "";
            for (Reminder rem : dueList) {
                NotificationHelper.showReminderNotification(getApplicationContext(), rem);
                reminderDao.markTriggered(rem, now);
                fired++;
                lastTitle = rem.title;
            }
            return new CheckResult(fired, lastTitle);
        }, res -> {
            checkCount++;
            lastCheckAt = System.currentTimeMillis();
            if (res != null && res.firedCount > 0) {
                triggeredCount += res.firedCount;
                Intent broadcast = new Intent(getApplicationContext(), ReminderReceiver.class);
                broadcast.setAction(ReminderReceiver.ACTION_REMINDER_TRIGGERED);
                broadcast.putExtra(ReminderReceiver.EXTRA_TRIGGERED_COUNT, res.firedCount);
                broadcast.putExtra(ReminderReceiver.EXTRA_LAST_TITLE, res.lastTitle);
                sendBroadcast(broadcast);
            }
            notifyListener();
            if (stopAfterCheck && !monitoring && startId > 0) {
                stopSelf(startId);
            }
        });
    }

    private void notifyListener() {
        if (statusListener != null) {
            statusListener.onStatusChanged(monitoring, checkCount, triggeredCount, lastCheckAt);
        }
    }

    private static final class CheckResult {
        final int firedCount;
        final String lastTitle;

        CheckResult(int firedCount, String lastTitle) {
            this.firedCount = firedCount;
            this.lastTitle = lastTitle;
        }
    }
}
