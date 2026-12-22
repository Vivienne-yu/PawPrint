package com.pawprint.archive.data.db;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 本地数据库与文件 IO 专用单线程池。
 *
 * 边界：
 * - 所有 SQLite 读写、头像压缩都在后台线程执行，绝不阻塞主线程；
 * - 结果统一通过主线程 Handler 回调给界面层。
 */
public final class DbExecutor {

    public interface Callback<T> {
        void onComplete(T result);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private DbExecutor() {
    }

    public static <T> void run(Callable<T> task, Callback<T> callback) {
        EXECUTOR.execute(() -> {
            T result = null;
            try {
                result = task.call();
            } catch (Exception ignored) {
                result = null;
            }
            final T finalResult = result;
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(finalResult));
            }
        });
    }

    public static void runVoid(Runnable task, Runnable onDone) {
        EXECUTOR.execute(() -> {
            try {
                task.run();
            } catch (Exception ignored) {
                // 静默兜底，防止后台线程未捕获异常崩溃
            }
            if (onDone != null) {
                MAIN_HANDLER.post(onDone);
            }
        });
    }
}
