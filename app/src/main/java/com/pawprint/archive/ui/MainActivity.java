package com.pawprint.archive.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.pawprint.archive.R;
import com.pawprint.archive.data.ApiClient;
import com.pawprint.archive.data.LocalNetworkPermission;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.databinding.ActivityMainBinding;
import com.pawprint.archive.receiver.NetworkReceiver;
import com.pawprint.archive.service.ReminderService;
import com.pawprint.archive.ui.home.HomeFragment;
import com.pawprint.archive.ui.mine.MineFragment;
import com.pawprint.archive.ui.record.RecordFragment;
import com.pawprint.archive.ui.reminder.ReminderFragment;

/**
 * 唯一承载页面容器的 Activity：标题栏 + 四个页签 + Fragment 容器。
 *
 * 边界：
 * - 本类只管「切换哪个页签」与全局网络状态横幅广播监听；
 * - 业务数据由各 Fragment 自己向数据层索取；
 * - 后续新增页面（建档、详情、提醒编辑、分享卡）走独立 Activity / Fragment，
 *   不往这里堆业务分支。
 */
public class MainActivity extends AppCompatActivity {

    private static final String STATE_CURRENT_TAB = "state_current_tab";
    private static final String TAG_HOME = "tab_home";
    private static final String TAG_RECORD = "tab_record";
    private static final String TAG_REMINDER = "tab_reminder";
    private static final String TAG_MINE = "tab_mine";

    private ActivityMainBinding binding;
    private SessionManager session;
    private String currentTag = TAG_HOME;

    private final NetworkReceiver systemNetworkReceiver = new NetworkReceiver();
    private boolean receiversRegistered = false;
    private boolean wasDisconnected = false;

    /** 接收 NetworkReceiver 转发的包内自定义广播（对应教材 8.5 自定义广播）。 */
    private final BroadcastReceiver networkStatusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean connected = intent.getBooleanExtra(NetworkReceiver.EXTRA_CONNECTED, true);
            handleNetworkState(connected);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        session = new SessionManager(this);

        binding.bottomNavigation.setOnItemSelectedListener(this::onTabSelected);

        // API 37 起访问本机后端属于"本地网络访问"，必须先拿到权限
        LocalNetworkPermission.requestIfNeeded(this);

        if (savedInstanceState == null) {
            binding.bottomNavigation.setSelectedItemId(R.id.tab_home);
            // App 每次启动时触发一次单次到期提醒扫描，扫完自动 stopSelf
            if (session.isLoggedIn()) {
                ReminderService.triggerOneShotCheck(this);
            }
        } else {
            currentTag = savedInstanceState.getString(STATE_CURRENT_TAB, TAG_HOME);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerNetworkReceivers();
        handleNetworkState(NetworkReceiver.isNetworkConnected(this));
    }

    @Override
    protected void onStop() {
        unregisterNetworkReceivers();
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    private void registerNetworkReceivers() {
        if (receiversRegistered) {
            return;
        }
        // 动态注册系统网络变化广播（CONNECTIVITY_ACTION）
        ContextCompat.registerReceiver(
                this,
                systemNetworkReceiver,
                new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION),
                ContextCompat.RECEIVER_EXPORTED
        );
        // 动态注册包内自定义网络状态广播（RECEIVER_NOT_EXPORTED）
        ContextCompat.registerReceiver(
                this,
                networkStatusReceiver,
                new IntentFilter(NetworkReceiver.ACTION_NETWORK_STATUS),
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
        receiversRegistered = true;
    }

    private void unregisterNetworkReceivers() {
        if (!receiversRegistered) {
            return;
        }
        try {
            unregisterReceiver(systemNetworkReceiver);
        } catch (IllegalArgumentException ignored) {
            // 忽略重复解绑
        }
        try {
            unregisterReceiver(networkStatusReceiver);
        } catch (IllegalArgumentException ignored) {
            // 忽略重复解绑
        }
        receiversRegistered = false;
    }

    private void handleNetworkState(boolean connected) {
        if (binding == null) {
            return;
        }
        binding.txtNetworkBanner.setVisibility(connected ? View.GONE : View.VISIBLE);
        if (!connected) {
            wasDisconnected = true;
            return;
        }
        if (wasDisconnected) {
            wasDisconnected = false;
            if (session.isLoggedIn()) {
                // 网络恢复后自动重试一次未完成的会话核对请求（M3-05）
                ApiClient.get("/auth/me", session.token(), result -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (result.isOk()) {
                        Toast.makeText(this, R.string.network_restored_ok, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.network_restored_plain, Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                Toast.makeText(this, R.string.network_restored_plain, Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_CURRENT_TAB, currentTag);
    }

    private boolean onTabSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        String tag;
        if (itemId == R.id.tab_record) {
            tag = TAG_RECORD;
        } else if (itemId == R.id.tab_reminder) {
            tag = TAG_REMINDER;
        } else if (itemId == R.id.tab_mine) {
            tag = TAG_MINE;
        } else {
            tag = TAG_HOME;
        }
        showFragment(tag);
        return true;
    }

    /** 使用 show/hide 缓存四个页签 Fragment，避免切页签反复销毁重建造成卡顿。 */
    private void showFragment(@NonNull String tag) {
        FragmentManager fm = getSupportFragmentManager();
        Fragment target = fm.findFragmentByTag(tag);
        if (tag.equals(currentTag) && target != null && !target.isHidden()) {
            return;
        }

        FragmentTransaction tx = fm.beginTransaction();
        tx.setReorderingAllowed(true);

        for (Fragment existing : fm.getFragments()) {
            if (existing != null && !existing.isHidden()) {
                tx.hide(existing);
            }
        }

        if (target == null) {
            target = createTabFragment(tag);
            tx.add(R.id.fragment_container, target, tag);
        } else {
            tx.show(target);
        }
        tx.commit();
        currentTag = tag;
    }

    private Fragment createTabFragment(@NonNull String tag) {
        if (TAG_RECORD.equals(tag)) {
            return new RecordFragment();
        }
        if (TAG_REMINDER.equals(tag)) {
            return new ReminderFragment();
        }
        if (TAG_MINE.equals(tag)) {
            return new MineFragment();
        }
        return new HomeFragment();
    }
}
