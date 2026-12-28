package com.pawprint.archive.ui.home;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.SharedSyncManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.databinding.FragmentHomeBinding;
import com.pawprint.archive.ui.auth.LoginActivity;
import com.pawprint.archive.ui.pet.PetDetailActivity;
import com.pawprint.archive.ui.pet.PetEditActivity;
import com.pawprint.archive.ui.pet.PetListAdapter;

import java.util.Collections;
import java.util.List;

/**
 * 首页：展示当前账号的宠物档案列表，或保持 M0 冻结的空状态。
 *
 * 边界：
 * - 未登录点「新建档案」仍拦截并跳转 LoginActivity（保留 M1 规则）；
 * - 列表按 owner_id 隔离，退出登录后立即回到空状态；
 * - 列表使用 ListView + PetListAdapter（对应教材 2.4）；
 * - 建档页 / 详情页变更后通过 ActivityResultLauncher（setResult 回传）刷新列表（对应教材 3.3）。
 */
public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private RecordDao recordDao;
    private ReminderDao reminderDao;
    private PetListAdapter adapter;

    private ActivityResultLauncher<Intent> loginLauncher;
    private ActivityResultLauncher<Intent> petFormLauncher;
    private ActivityResultLauncher<Intent> petDetailLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(requireContext());
        petDao = new PetDao(requireContext());
        recordDao = new RecordDao(requireContext());
        reminderDao = new ReminderDao(requireContext());

        loginLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> loadPets());

        petFormLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        loadPets();
                    }
                });

        petDetailLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        loadPets();
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        adapter = new PetListAdapter(requireContext());
        binding.listPets.setAdapter(adapter);

        binding.btnEmptyAdd.setOnClickListener(v -> onAddPetClick());
        binding.btnAddPet.setOnClickListener(v -> onAddPetClick());
        binding.btnEmptyJoinShared.setOnClickListener(v -> onJoinSharedClick());
        binding.btnJoinShared.setOnClickListener(v -> onJoinSharedClick());

        binding.listPets.setOnItemClickListener((parent, view, position, id) -> {
            Pet pet = adapter.getItem(position);
            Intent intent = new Intent(requireContext(), PetDetailActivity.class);
            intent.putExtra(PetDetailActivity.EXTRA_PET_ID, pet.id);
            petDetailLauncher.launch(intent);
        });

        binding.listPets.setOnItemLongClickListener((parent, view, position, id) -> {
            Pet pet = adapter.getItem(position);
            confirmDeletePet(pet);
            return true;
        });

        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadPets();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            loadPets();
        }
    }

    private void onAddPetClick() {
        if (session.isLoggedIn()) {
            petFormLauncher.launch(new Intent(requireContext(), PetEditActivity.class));
        } else {
            Toast.makeText(requireContext(), R.string.tip_login_required, Toast.LENGTH_SHORT).show();
            loginLauncher.launch(new Intent(requireContext(), LoginActivity.class));
        }
    }

    private void onJoinSharedClick() {
        if (!session.isLoggedIn()) {
            Toast.makeText(requireContext(), R.string.tip_login_required, Toast.LENGTH_SHORT).show();
            loginLauncher.launch(new Intent(requireContext(), LoginActivity.class));
            return;
        }
        EditText input = new EditText(requireContext());
        input.setHint(R.string.shared_join_code_hint);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{
                new InputFilter.AllCaps(),
                new InputFilter.LengthFilter(6)
        });
        int pad = Math.round(18 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(requireContext());
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.shared_join_title)
                .setMessage(R.string.shared_join_desc)
                .setView(box)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.shared_join_confirm, (d, w) -> {
                    String code = input.getText() == null ? "" : input.getText().toString().trim();
                    if (TextUtils.isEmpty(code)) {
                        Toast.makeText(requireContext(), R.string.shared_join_empty_error, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    joinByShareCode(code);
                })
                .show();
    }

    private void joinByShareCode(String code) {
        Toast.makeText(requireContext(), R.string.shared_joining_tip, Toast.LENGTH_SHORT).show();
        android.content.Context appCtx = requireContext().getApplicationContext();
        DbExecutor.run(() -> SharedSyncManager.joinByCode(appCtx, code), res -> {
            if (!isAdded() || binding == null) {
                return;
            }
            if (res != null && res.ok) {
                Toast.makeText(requireContext(), R.string.shared_join_success, Toast.LENGTH_SHORT).show();
                loadPets();
                if (res.localPetId > 0) {
                    Intent intent = new Intent(requireContext(), PetDetailActivity.class);
                    intent.putExtra(PetDetailActivity.EXTRA_PET_ID, res.localPetId);
                    petDetailLauncher.launch(intent);
                }
            } else {
                String msg = (res == null || TextUtils.isEmpty(res.message))
                        ? getString(R.string.shared_join_failed)
                        : res.message;
                Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadPets() {
        if (binding == null) {
            return;
        }
        if (!session.isLoggedIn()) {
            renderList(Collections.emptyList());
            return;
        }
        long ownerId = session.userId();
        android.content.Context appCtx = requireContext().getApplicationContext();
        // 先即时渲染本地缓存，再后台静默拉取共享宠物最新列表
        DbExecutor.run(() -> petDao.queryAllByOwner(ownerId), pets -> {
            if (!isAdded() || binding == null) {
                return;
            }
            if (!session.isLoggedIn()) {
                renderList(Collections.emptyList());
                return;
            }
            renderList(pets == null ? Collections.emptyList() : pets);
            DbExecutor.run(() -> {
                SharedSyncManager.syncMySharedPets(appCtx);
                return petDao.queryAllByOwner(ownerId);
            }, syncedPets -> {
                if (!isAdded() || binding == null || !session.isLoggedIn()) {
                    return;
                }
                renderList(syncedPets == null ? Collections.emptyList() : syncedPets);
            });
        });
    }

    private void renderList(List<Pet> pets) {
        boolean empty = pets.isEmpty();
        binding.groupEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.groupList.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(pets);
        if (!empty) {
            binding.txtPetCount.setText(getString(R.string.home_pet_count_format, pets.size()));
        }
    }

    /** 长按宠物删除二次确认（对应教材 2.5 AlertDialog，同时删库与删头像文件）。 */
    private void confirmDeletePet(Pet pet) {
        boolean shared = pet.isShared && pet.remoteId > 0;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_delete_pet_title)
                .setMessage(getString(shared
                        ? R.string.dialog_delete_shared_pet_msg
                        : R.string.dialog_delete_pet_msg, pet.name))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) -> {
                    android.content.Context appCtx = requireContext().getApplicationContext();
                    DbExecutor.run(() -> {
                        if (shared) {
                            SharedSyncManager.SyncResult leave =
                                    SharedSyncManager.leaveSharing(appCtx, pet);
                            if (!leave.ok) {
                                return leave;
                            }
                        }
                        SharedSyncManager.deleteLocalPet(appCtx, pet.id);
                        return null;
                    }, leave -> {
                        if (isAdded() && binding != null) {
                            if (leave != null && !leave.ok) {
                                Toast.makeText(requireContext(), R.string.shared_leave_failed,
                                        Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(requireContext(), R.string.pet_deleted, Toast.LENGTH_SHORT).show();
                                loadPets();
                            }
                        }
                    });
                })
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
