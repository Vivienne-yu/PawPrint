package com.pawprint.archive.ui.home;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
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
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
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

    private void loadPets() {
        if (binding == null) {
            return;
        }
        if (!session.isLoggedIn()) {
            renderList(Collections.emptyList());
            return;
        }
        long ownerId = session.userId();
        DbExecutor.run(() -> petDao.queryAllByOwner(ownerId), pets -> {
            if (!isAdded() || binding == null) {
                return;
            }
            if (!session.isLoggedIn()) {
                renderList(Collections.emptyList());
                return;
            }
            renderList(pets == null ? Collections.emptyList() : pets);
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
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_delete_pet_title)
                .setMessage(getString(R.string.dialog_delete_pet_msg, pet.name))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) ->
                        DbExecutor.runVoid(() -> {
                            reminderDao.deleteByPetId(pet.id);
                            recordDao.deleteByPetId(pet.id);
                            petDao.deleteById(pet.id);
                            PhotoStore.deleteFileQuietly(pet.avatarPath);
                        }, () -> {
                            if (isAdded() && binding != null) {
                                Toast.makeText(requireContext(), R.string.pet_deleted, Toast.LENGTH_SHORT).show();
                                loadPets();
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
