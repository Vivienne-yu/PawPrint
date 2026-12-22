package com.pawprint.archive.ui.reminder;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PermissionHelper;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Reminder;
import com.pawprint.archive.databinding.FragmentReminderBinding;
import com.pawprint.archive.receiver.ReminderReceiver;
import com.pawprint.archive.service.ReminderService;
import com.pawprint.archive.ui.auth.LoginActivity;

import java.util.Collections;
import java.util.List;

/**
 * 「提醒」页：管理宠物疫苗/驱虫/生日提醒，演示 Service 启停与绑定通信 + 广播刷新 + 通知权限引导。
 */
public class ReminderFragment extends Fragment
        implements ReminderService.StatusListener, ReminderReceiver.OnReminderTriggeredListener {

    private FragmentReminderBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private ReminderDao reminderDao;
    private ReminderListAdapter adapter;

    private ReminderService boundService;
    private boolean bindRequested = false;

    private ActivityResultLauncher<Intent> editLauncher;
    private ActivityResultLauncher<Intent> loginLauncher;
    private ActivityResultLauncher<String> notifPermissionLauncher;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (service instanceof ReminderService.ReminderBinder) {
                boundService = ((ReminderService.ReminderBinder) service).getService();
                boundService.setStatusListener(ReminderFragment.this);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundService = null;
            renderServiceStopped();
        }
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(requireContext());
        petDao = new PetDao(requireContext());
        reminderDao = new ReminderDao(requireContext());

        editLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        loadReminders();
                        bindIfRunning();
                    }
                });

        loginLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> loadReminders());

        notifPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    renderNotificationPermissionBanner();
                    if (!granted && isAdded()) {
                        showNotificationDeniedDialog();
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentReminderBinding.inflate(inflater, container, false);
        adapter = new ReminderListAdapter(requireContext(), (reminder, enabled) ->
                DbExecutor.runVoid(() -> reminderDao.setEnabled(reminder.id, enabled), () -> {
                    if (isAdded()) {
                        loadReminders();
                    }
                }));

        binding.listReminders.setAdapter(adapter);
        binding.listReminders.setOnItemClickListener((parent, view, position, id) -> {
            Reminder rem = adapter.getItem(position);
            Intent intent = new Intent(requireContext(), ReminderEditActivity.class);
            intent.putExtra(ReminderEditActivity.EXTRA_REMINDER_ID, rem.id);
            editLauncher.launch(intent);
        });
        binding.listReminders.setOnItemLongClickListener((parent, view, position, id) -> {
            Reminder rem = adapter.getItem(position);
            confirmDeleteReminder(rem);
            return true;
        });

        binding.btnEmptyAdd.setOnClickListener(v -> onAddClick());
        binding.btnAddReminder.setOnClickListener(v -> onAddClick());
        binding.btnEnableNotif.setOnClickListener(v -> requestNotificationPermission());
        binding.btnServiceStart.setOnClickListener(v -> startAndBindService());
        binding.btnServiceStop.setOnClickListener(v -> stopAndUnbindService());

        return binding.getRoot();
    }

    @Override
    public void onStart() {
        super.onStart();
        ReminderReceiver.addListener(this);
        bindIfRunning();
    }

    @Override
    public void onResume() {
        super.onResume();
        renderNotificationPermissionBanner();
        loadReminders();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            renderNotificationPermissionBanner();
            loadReminders();
            bindIfRunning();
        }
    }

    @Override
    public void onStop() {
        ReminderReceiver.removeListener(this);
        unbindFromService();
        super.onStop();
    }

    private void onAddClick() {
        if (!session.isLoggedIn()) {
            Toast.makeText(requireContext(), R.string.reminder_need_login, Toast.LENGTH_SHORT).show();
            loginLauncher.launch(new Intent(requireContext(), LoginActivity.class));
            return;
        }
        // 新建提醒前如果还没给通知权限，先温柔提示一次（不阻断建提醒）
        if (!PermissionHelper.hasNotificationPermission(requireContext())
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }

        long ownerId = session.userId();
        DbExecutor.run(() -> petDao.countByOwner(ownerId), count -> {
            if (!isAdded()) {
                return;
            }
            if (count == null || count <= 0) {
                Toast.makeText(requireContext(), R.string.reminder_need_pet, Toast.LENGTH_SHORT).show();
                return;
            }
            editLauncher.launch(new Intent(requireContext(), ReminderEditActivity.class));
        });
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                showNotificationDeniedDialog();
            } else {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    private void showNotificationDeniedDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_perm_title)
                .setMessage(R.string.reminder_perm_denied_msg)
                .setPositiveButton(R.string.dialog_perm_go_settings, (dialog, which) ->
                        startActivity(PermissionHelper.createAppSettingsIntent(requireContext())))
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void renderNotificationPermissionBanner() {
        if (binding == null) {
            return;
        }
        boolean granted = PermissionHelper.hasNotificationPermission(requireContext());
        binding.bannerNotifPerm.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    private void startAndBindService() {
        Context ctx = requireContext();
        ReminderService.startMonitoring(ctx);
        Intent intent = new Intent(ctx, ReminderService.class);
        if (!bindRequested) {
            bindRequested = ctx.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        } else if (boundService != null) {
            boundService.checkNowFromClient();
        }
        Toast.makeText(ctx, R.string.reminder_service_started_toast, Toast.LENGTH_SHORT).show();
    }

    private void stopAndUnbindService() {
        Context ctx = requireContext();
        unbindFromService();
        ctx.stopService(new Intent(ctx, ReminderService.class));
        renderServiceStopped();
        Toast.makeText(ctx, R.string.reminder_service_stopped_toast, Toast.LENGTH_SHORT).show();
    }

    /** 以 flags=0 绑定，仅在服务已运行时挂接实时状态回调，避免被动拉起已停止的服务。 */
    private void bindIfRunning() {
        if (!isAdded() || bindRequested) {
            return;
        }
        Intent intent = new Intent(requireContext(), ReminderService.class);
        bindRequested = requireContext().bindService(intent, serviceConnection, 0);
    }

    private void unbindFromService() {
        if (boundService != null) {
            boundService.setStatusListener(null);
            boundService = null;
        }
        if (bindRequested && isAdded()) {
            try {
                requireContext().unbindService(serviceConnection);
            } catch (IllegalArgumentException ignored) {
                // 已解绑则忽略
            }
        }
        bindRequested = false;
    }

    @Override
    public void onStatusChanged(boolean monitoring, int checkCount, int triggeredCount, long lastCheckAt) {
        if (!isAdded() || binding == null) {
            return;
        }
        if (monitoring) {
            binding.txtServiceStatus.setText(getString(R.string.reminder_service_running_format, checkCount));
            binding.btnServiceStart.setVisibility(View.GONE);
            binding.btnServiceStop.setVisibility(View.VISIBLE);
        } else {
            renderServiceStopped();
        }
    }

    private void renderServiceStopped() {
        if (binding != null) {
            binding.txtServiceStatus.setText(R.string.reminder_service_unbound);
            binding.btnServiceStart.setVisibility(View.VISIBLE);
            binding.btnServiceStop.setVisibility(View.GONE);
        }
    }

    @Override
    public void onReminderTriggered(int count, String lastTitle) {
        if (!isAdded() || binding == null) {
            return;
        }
        if (!TextUtils.isEmpty(lastTitle)) {
            Toast.makeText(requireContext(),
                    getString(R.string.reminder_triggered_toast, lastTitle),
                    Toast.LENGTH_SHORT).show();
        }
        loadReminders();
    }

    private void loadReminders() {
        if (binding == null) {
            return;
        }
        boolean loggedIn = session.isLoggedIn();
        binding.cardServiceStatus.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        if (!loggedIn) {
            renderList(Collections.emptyList());
            return;
        }
        long ownerId = session.userId();
        DbExecutor.run(() -> reminderDao.queryAllByOwner(ownerId), list -> {
            if (!isAdded() || binding == null) {
                return;
            }
            if (!session.isLoggedIn()) {
                renderList(Collections.emptyList());
                return;
            }
            renderList(list == null ? Collections.emptyList() : list);
        });
    }

    private void renderList(List<Reminder> list) {
        boolean empty = list.isEmpty();
        binding.groupEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.groupList.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(list);
        if (!empty) {
            binding.txtReminderCount.setText(getString(R.string.reminder_count_format, list.size()));
        }
    }

    private void confirmDeleteReminder(Reminder rem) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_delete_reminder_title)
                .setMessage(getString(R.string.dialog_delete_reminder_msg, rem.title))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) ->
                        DbExecutor.runVoid(() -> reminderDao.deleteById(rem.id), () -> {
                            if (isAdded()) {
                                Toast.makeText(requireContext(), R.string.reminder_deleted, Toast.LENGTH_SHORT).show();
                                loadReminders();
                            }
                        }))
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
