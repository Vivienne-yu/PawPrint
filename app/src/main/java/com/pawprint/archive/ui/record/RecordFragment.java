package com.pawprint.archive.ui.record;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.pawprint.archive.R;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.databinding.FragmentRecordBinding;
import com.pawprint.archive.ui.pet.PetDetailActivity;
import com.pawprint.archive.ui.pet.RecordListAdapter;

import java.util.Collections;
import java.util.List;

/**
 * 「记录」页：汇总展示当前账号下所有宠物的成长记录时间线；无数据时保持 M0 冻结空状态。
 */
public class RecordFragment extends Fragment {

    private FragmentRecordBinding binding;
    private SessionManager session;
    private RecordDao recordDao;
    private RecordListAdapter adapter;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(requireContext());
        recordDao = new RecordDao(requireContext());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRecordBinding.inflate(inflater, container, false);
        adapter = new RecordListAdapter(requireContext(), true);
        binding.listAllRecords.setAdapter(adapter);
        binding.listAllRecords.setOnItemClickListener((parent, view, position, id) -> {
            PetRecord record = adapter.getItem(position);
            Intent intent = new Intent(requireContext(), PetDetailActivity.class);
            intent.putExtra(PetDetailActivity.EXTRA_PET_ID, record.petId);
            intent.putExtra(PetDetailActivity.EXTRA_EDIT_RECORD_ID, record.id);
            startActivity(intent);
        });
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadRecords();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            loadRecords();
        }
    }

    private void loadRecords() {
        if (binding == null) {
            return;
        }
        if (!session.isLoggedIn()) {
            renderList(Collections.emptyList());
            return;
        }
        long ownerId = session.userId();
        DbExecutor.run(() -> recordDao.queryAllByOwner(ownerId), records -> {
            if (!isAdded() || binding == null) {
                return;
            }
            if (!session.isLoggedIn()) {
                renderList(Collections.emptyList());
                return;
            }
            renderList(records == null ? Collections.emptyList() : records);
        });
    }

    private void renderList(List<PetRecord> records) {
        boolean empty = records.isEmpty();
        binding.groupEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.groupList.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(records);
        if (!empty) {
            binding.txtRecordHeader.setText(getString(R.string.record_list_header_format, records.size()));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
