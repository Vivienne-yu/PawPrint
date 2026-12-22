package com.pawprint.archive.ui.mine;

import android.content.Context;
import android.content.Intent;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.pawprint.archive.R;
import com.pawprint.archive.data.ApiClient;
import com.pawprint.archive.data.JsonBackupExporter;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.XmlBackupManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.data.model.Reminder;
import com.pawprint.archive.databinding.FragmentMineBinding;
import com.pawprint.archive.ui.auth.LoginActivity;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「我的」页：账号登录态管理 + 本地 JSON 备份导出。
 *
 * 边界：
 * - 是否登录以 SessionManager 为准，退出登录失败也照样清本地；
 * - 导出入口演示 TP24（JSON 生成）、TP03（ProgressBar）与 TP25（教材 4.4 AsyncTask 对照）。
 */
public class MineFragment extends Fragment {

    private FragmentMineBinding binding;
    private SessionManager session;
    private ActivityResultLauncher<Intent> loginLauncher;
    private ExportJsonTask exportTask;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(requireContext());
        loginLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> render());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMineBinding.inflate(inflater, container, false);
        binding.btnLogin.setOnClickListener(v ->
                loginLauncher.launch(new Intent(requireContext(), LoginActivity.class)));
        binding.btnExportJson.setOnClickListener(v -> startJsonExport());
        binding.btnExportXml.setOnClickListener(v -> startXmlExport());
        binding.btnImportXml.setOnClickListener(v -> startXmlImport());
        binding.btnLogout.setOnClickListener(v -> logout());
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        render();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            render();
        }
    }

    private void render() {
        if (binding == null) {
            return;
        }
        boolean loggedIn = session.isLoggedIn();
        binding.groupLoggedOut.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
        binding.groupLoggedIn.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        if (loggedIn) {
            binding.txtNickname.setText(session.nickname());
            binding.txtUsername.setText(getString(R.string.mine_username_format, session.username()));
            loadOverviewCounts();
        } else {
            binding.txtExportResult.setVisibility(View.GONE);
            binding.progressExport.setVisibility(View.GONE);
        }
    }

    private void loadOverviewCounts() {
        Context appCtx = requireContext().getApplicationContext();
        long ownerId = session.userId();
        DbExecutor.run(() -> {
            int pets = new PetDao(appCtx).countByOwner(ownerId);
            int records = new RecordDao(appCtx).queryAllByOwner(ownerId).size();
            int reminders = new ReminderDao(appCtx).queryAllByOwner(ownerId).size();
            return new int[]{pets, records, reminders};
        }, counts -> {
            if (!isAdded() || binding == null || counts == null) {
                return;
            }
            binding.txtStatPets.setText(String.valueOf(counts[0]));
            binding.txtStatRecords.setText(String.valueOf(counts[1]));
            binding.txtStatReminders.setText(String.valueOf(counts[2]));
        });
    }

    @SuppressWarnings("deprecation")
    private void startJsonExport() {
        if (!session.isLoggedIn()) {
            return;
        }
        if (exportTask != null && exportTask.getStatus() == AsyncTask.Status.RUNNING) {
            return;
        }
        exportTask = new ExportJsonTask(this, requireContext().getApplicationContext(),
                session.userId(), session.username());
        exportTask.execute();
    }

    /** M4：XmlSerializer 导出当前账号 pets + records 到 files/backup/export.xml（对应教材 6.3）。 */
    private void startXmlExport() {
        if (!session.isLoggedIn()) {
            return;
        }
        Context appCtx = requireContext().getApplicationContext();
        long ownerId = session.userId();
        binding.btnExportXml.setEnabled(false);
        DbExecutor.run(() -> {
            PetDao petDao = new PetDao(appCtx);
            RecordDao recordDao = new RecordDao(appCtx);
            List<Pet> pets = petDao.queryAllByOwner(ownerId);
            List<PetRecord> records = recordDao.queryAllByOwner(ownerId);
            XmlBackupManager.exportXml(appCtx, ownerId, pets, records);
            return new int[]{pets.size(), records.size()};
        }, counts -> {
            if (!isAdded() || binding == null) {
                return;
            }
            binding.btnExportXml.setEnabled(true);
            if (counts != null) {
                String msg = getString(R.string.mine_xml_export_done_format, counts[0], counts[1]);
                binding.txtExportResult.setText(msg);
                binding.txtExportResult.setVisibility(View.VISIBLE);
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(requireContext(), R.string.mine_backup_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** M4：XmlPullParser 解析 export.xml 并按名字去重恢复缺失的宠物与记录（对应教材 6.3）。 */
    private void startXmlImport() {
        if (!session.isLoggedIn()) {
            return;
        }
        Context appCtx = requireContext().getApplicationContext();
        long ownerId = session.userId();
        binding.btnImportXml.setEnabled(false);
        DbExecutor.run(() -> {
            XmlBackupManager.ParsedBackup parsed = XmlBackupManager.parseXml(appCtx);
            if (parsed == null) {
                return new int[]{-1, 0, 0};
            }
            PetDao petDao = new PetDao(appCtx);
            RecordDao recordDao = new RecordDao(appCtx);
            List<Pet> existing = petDao.queryAllByOwner(ownerId);
            Set<String> existingNames = new HashSet<>();
            for (Pet p : existing) {
                existingNames.add(p.name);
            }
            Map<Long, Long> idMap = new HashMap<>();
            int restoredPets = 0;
            for (Pet p : parsed.pets) {
                if (existingNames.contains(p.name)) {
                    continue;
                }
                long oldId = p.id;
                p.id = 0;
                p.ownerId = ownerId;
                long newId = petDao.insert(p);
                if (newId > 0) {
                    idMap.put(oldId, newId);
                    existingNames.add(p.name);
                    restoredPets++;
                }
            }
            for (PetRecord r : parsed.records) {
                Long mappedPetId = idMap.get(r.petId);
                if (mappedPetId != null) {
                    r.id = 0;
                    r.petId = mappedPetId;
                    recordDao.insert(r);
                }
            }
            return new int[]{parsed.pets.size(), parsed.records.size(), restoredPets};
        }, counts -> {
            if (!isAdded() || binding == null) {
                return;
            }
            binding.btnImportXml.setEnabled(true);
            if (counts == null) {
                Toast.makeText(requireContext(), R.string.mine_xml_import_failed, Toast.LENGTH_SHORT).show();
            } else if (counts[0] < 0) {
                Toast.makeText(requireContext(), R.string.mine_xml_import_none, Toast.LENGTH_SHORT).show();
            } else {
                String msg = getString(R.string.mine_xml_import_done_format, counts[0], counts[1], counts[2]);
                binding.txtExportResult.setText(msg);
                binding.txtExportResult.setVisibility(View.VISIBLE);
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void logout() {
        String token = session.token();
        binding.btnLogout.setEnabled(false);
        ApiClient.post("/auth/logout", null, token, result -> {
            if (!isAdded() || binding == null) {
                return;
            }
            binding.btnLogout.setEnabled(true);
            session.clear();
            render();
            Toast.makeText(requireContext(), R.string.mine_logout_done, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onDestroyView() {
        if (exportTask != null) {
            exportTask.cancel(false);
            exportTask = null;
        }
        super.onDestroyView();
        binding = null;
    }

    /**
     * 教材第 4.4 节 AsyncTask 异步任务对照实现（生产环境已废弃，此处仅作本地批量导出进度演示；
     * 网络请求与常规 SQLite 读写仍统一走 ExecutorService）。
     */
    @SuppressWarnings("deprecation")
    private static final class ExportJsonTask extends AsyncTask<Void, Integer, ExportResult> {

        private final WeakReference<MineFragment> fragmentRef;
        private final Context appContext;
        private final long ownerId;
        private final String username;

        ExportJsonTask(MineFragment fragment, Context appContext, long ownerId, String username) {
            this.fragmentRef = new WeakReference<>(fragment);
            this.appContext = appContext;
            this.ownerId = ownerId;
            this.username = username;
        }

        @Override
        protected void onPreExecute() {
            MineFragment f = fragmentRef.get();
            if (f == null || f.binding == null) {
                return;
            }
            f.binding.btnExportJson.setEnabled(false);
            f.binding.btnExportJson.setText(R.string.mine_backup_working);
            f.binding.progressExport.setProgress(0);
            f.binding.progressExport.setVisibility(View.VISIBLE);
            f.binding.txtExportResult.setVisibility(View.GONE);
        }

        @Override
        protected ExportResult doInBackground(Void... voids) {
            try {
                PetDao petDao = new PetDao(appContext);
                RecordDao recordDao = new RecordDao(appContext);
                ReminderDao reminderDao = new ReminderDao(appContext);

                List<Pet> pets = petDao.queryAllByOwner(ownerId);
                publishProgress(30);

                List<PetRecord> records = recordDao.queryAllByOwner(ownerId);
                publishProgress(65);

                List<Reminder> reminders = reminderDao.queryAllByOwner(ownerId);
                publishProgress(85);

                File file = JsonBackupExporter.export(
                        appContext, ownerId, username, pets, records, reminders);
                publishProgress(100);
                return new ExportResult(true, file, pets.size(), records.size(), reminders.size());
            } catch (Exception ignored) {
                return new ExportResult(false, null, 0, 0, 0);
            }
        }

        @Override
        protected void onProgressUpdate(Integer... values) {
            MineFragment f = fragmentRef.get();
            if (f != null && f.binding != null && values != null && values.length > 0) {
                f.binding.progressExport.setProgress(values[0]);
            }
        }

        @Override
        protected void onPostExecute(ExportResult result) {
            MineFragment f = fragmentRef.get();
            if (f == null || !f.isAdded() || f.binding == null) {
                return;
            }
            f.binding.btnExportJson.setEnabled(true);
            f.binding.btnExportJson.setText(R.string.mine_backup_btn);
            if (result != null && result.success && result.file != null) {
                String summary = f.getString(
                        R.string.mine_backup_done_format,
                        result.petCount,
                        result.recordCount,
                        result.reminderCount
                );
                f.binding.txtExportResult.setText(summary);
                f.binding.txtExportResult.setVisibility(View.VISIBLE);
                Toast.makeText(f.requireContext(), summary, Toast.LENGTH_SHORT).show();
            } else {
                f.binding.progressExport.setVisibility(View.GONE);
                Toast.makeText(f.requireContext(), R.string.mine_backup_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static final class ExportResult {
        final boolean success;
        final File file;
        final int petCount;
        final int recordCount;
        final int reminderCount;

        ExportResult(boolean success, File file, int petCount, int recordCount, int reminderCount) {
            this.success = success;
            this.file = file;
            this.petCount = petCount;
            this.recordCount = recordCount;
            this.reminderCount = reminderCount;
        }
    }
}
