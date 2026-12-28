package com.pawprint.archive.ui.pet;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.SharedSyncManager;
import com.pawprint.archive.data.db.BadgeDao;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.GrowthBadge;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.data.model.SharedActivityLog;
import com.pawprint.archive.databinding.ActivityPetDetailBinding;
import com.pawprint.archive.ui.album.PetAlbumActivity;
import com.pawprint.archive.ui.badge.BadgeUnlockDialog;
import com.pawprint.archive.ui.card.GrowthCardActivity;
import com.pawprint.archive.ui.shared.SharedPanelDialog;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 宠物详情与成长记录时间线页。
 *
 * 对应教材技术点：
 * - TP13 SQLite 查询/插入/删除（pets + records）
 * - TP14 ListView + BaseAdapter（RecordListAdapter 时间线复用）
 * - TP16 Activity 间数据传递（Intent.getLongExtra + setResult 通知首页刷新）
 * - TP18 AlertDialog（新增记录表单、删除宠物/记录二次确认）+ DatePickerDialog
 * - TP19 RadioButton（记录类型选择）
 */
public class PetDetailActivity extends AppCompatActivity {

    public static final String EXTRA_PET_ID = "extra_pet_id";
    public static final String EXTRA_EDIT_RECORD_ID = "extra_edit_record_id";

    private ActivityPetDetailBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private RecordDao recordDao;
    private ReminderDao reminderDao;
    private BadgeDao badgeDao;
    private RecordListAdapter recordAdapter;

    private long petId = -1L;
    private long pendingEditRecordId = -1L;
    private Pet currentPet;
    private List<String> sharedMembers = new java.util.ArrayList<>();
    private List<SharedActivityLog> sharedActivities = new java.util.ArrayList<>();

    private ActivityResultLauncher<Intent> editLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPetDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        petId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);
        pendingEditRecordId = getIntent().getLongExtra(EXTRA_EDIT_RECORD_ID, -1L);
        if (petId <= 0) {
            Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        session = new SessionManager(this);
        petDao = new PetDao(this);
        recordDao = new RecordDao(this);
        reminderDao = new ReminderDao(this);
        badgeDao = new BadgeDao(this);
        recordAdapter = new RecordListAdapter(this, false);

        editLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK) {
                        setResult(RESULT_OK);
                        loadData();
                    }
                });

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.listRecords.setAdapter(recordAdapter);
        binding.listRecords.setOnItemClickListener((parent, view, position, id) -> {
            PetRecord record = recordAdapter.getItem(position);
            showRecordDialog(record);
        });
        binding.listRecords.setOnItemLongClickListener((parent, view, position, id) -> {
            PetRecord record = recordAdapter.getItem(position);
            confirmDeleteRecord(record);
            return true;
        });

        binding.btnShareCard.setOnClickListener(v -> {
            Intent intent = new Intent(this, GrowthCardActivity.class);
            intent.putExtra(GrowthCardActivity.EXTRA_PET_ID, petId);
            startActivity(intent);
        });
        binding.btnPetAlbum.setOnClickListener(v -> {
            Intent intent = new Intent(this, PetAlbumActivity.class);
            intent.putExtra(PetAlbumActivity.EXTRA_PET_ID, petId);
            startActivity(intent);
        });
        binding.btnEditPet.setOnClickListener(v -> {
            Intent intent = new Intent(this, PetEditActivity.class);
            intent.putExtra(PetEditActivity.EXTRA_PET_ID, petId);
            editLauncher.launch(intent);
        });
        binding.btnDeletePet.setOnClickListener(v -> confirmDeletePet());
        binding.btnAddRecord.setOnClickListener(v -> showRecordDialog(null));
        binding.cardSharedBar.setOnClickListener(v -> onSharedBarClicked());
        binding.btnSharedAction.setOnClickListener(v -> onSharedBarClicked());

        loadData();
    }

    private void loadData() {
        DbExecutor.run(() -> {
            Pet pet = petDao.queryById(petId);
            if (pet == null) {
                return null;
            }
            List<PetRecord> records = recordDao.queryByPet(petId);
            return new DetailData(pet, records);
        }, data -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (data == null || data.pet == null) {
                Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            currentPet = data.pet;
            renderPetHeader(data.pet);
            renderSharedBar(data.pet);
            renderRecords(data.records);

            if (data.pet.isShared && data.pet.remoteId > 0) {
                syncSharedPetFromCloud(false);
            }
        });
    }

    private void renderSharedBar(Pet pet) {
        if (pet == null || !pet.isShared || pet.remoteId <= 0) {
            binding.txtSharedStatus.setText(R.string.shared_bar_off_title);
            binding.txtSharedLatest.setText(R.string.shared_bar_off_desc);
            binding.btnSharedAction.setText(R.string.shared_bar_enable_btn);
            return;
        }
        String code = TextUtils.isEmpty(pet.shareCode) ? "------" : pet.shareCode;
        binding.txtSharedStatus.setText(
                getString(R.string.shared_bar_on_title_format, Math.max(1, pet.memberCount), code));
        if (sharedActivities != null && !sharedActivities.isEmpty()) {
            SharedActivityLog latest = sharedActivities.get(0);
            binding.txtSharedLatest.setText(
                    getString(R.string.shared_bar_latest_format, latest.actorName, latest.summary));
        } else {
            binding.txtSharedLatest.setText(R.string.shared_bar_on_desc);
        }
        binding.btnSharedAction.setText(R.string.shared_bar_view_btn);
    }

    private void onSharedBarClicked() {
        if (currentPet == null) {
            return;
        }
        if (!session.isLoggedIn()) {
            Toast.makeText(this, R.string.tip_login_required, Toast.LENGTH_SHORT).show();
            return;
        }
        if (currentPet.isShared && currentPet.remoteId > 0) {
            syncSharedPetFromCloud(true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.shared_enable_title)
                .setMessage(getString(R.string.shared_enable_msg, currentPet.name))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.shared_enable_confirm, (d, w) -> {
                    Toast.makeText(this, R.string.shared_enabling_tip, Toast.LENGTH_SHORT).show();
                    DbExecutor.run(() -> SharedSyncManager.enableSharing(getApplicationContext(), petId), res -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (res != null && res.ok) {
                            sharedMembers = res.memberNames;
                            sharedActivities = res.activities;
                            setResult(RESULT_OK);
                            loadData();
                            SharedPanelDialog.show(this, res.shareCode, sharedMembers, sharedActivities);
                        } else {
                            String msg = (res == null || TextUtils.isEmpty(res.message))
                                    ? getString(R.string.shared_sync_failed)
                                    : res.message;
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .show();
    }

    private void syncSharedPetFromCloud(boolean openPanelAfter) {
        DbExecutor.run(() -> {
            SharedSyncManager.SyncResult sync = SharedSyncManager.syncPetDetail(getApplicationContext(), petId);
            Pet pet = petDao.queryById(petId);
            List<PetRecord> records = recordDao.queryByPet(petId);
            return new SyncDetailBundle(sync, pet, records);
        }, bundle -> {
            if (isFinishing() || isDestroyed() || bundle == null) {
                return;
            }
            if (bundle.sync != null && bundle.sync.ok) {
                sharedMembers = bundle.sync.memberNames;
                sharedActivities = bundle.sync.activities;
            }
            if (bundle.pet != null) {
                currentPet = bundle.pet;
                renderPetHeader(bundle.pet);
                renderSharedBar(bundle.pet);
                renderRecords(bundle.records);
            }
            if (openPanelAfter && currentPet != null) {
                SharedPanelDialog.show(this, currentPet.shareCode, sharedMembers, sharedActivities);
            }
        });
    }

    private void renderPetHeader(Pet pet) {
        binding.toolbar.setTitle(pet.name);
        binding.txtName.setText(pet.name);
        binding.txtSpeciesBadge.setText(pet.species);

        String breed = TextUtils.isEmpty(pet.breed)
                ? getString(R.string.pet_detail_breed_unset)
                : pet.breed;
        binding.txtBreedGender.setText(breed + " · " + PetListAdapter.formatGender(this, pet.gender));

        String birthday = TextUtils.isEmpty(pet.birthday)
                ? getString(R.string.pet_detail_birthday_unset)
                : getString(R.string.pet_detail_birthday_format, pet.birthday);
        String weight = pet.weightKg == null
                ? getString(R.string.pet_detail_weight_unset)
                : String.format(Locale.CHINA, getString(R.string.pet_detail_weight_format), pet.weightKg);
        binding.txtBirthdayWeight.setText(birthday + " · " + weight);

        showDefaultAvatar();
        if (!TextUtils.isEmpty(pet.avatarPath)) {
            int px = Math.round(80 * getResources().getDisplayMetrics().density);
            String path = pet.avatarPath;
            DbExecutor.run(() -> PhotoStore.loadThumbnail(path, px), bitmap -> {
                if (!isFinishing() && !isDestroyed() && bitmap != null) {
                    showPhotoAvatar(bitmap);
                }
            });
        }
    }

    private void showDefaultAvatar() {
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        binding.imgAvatar.setPadding(pad, pad, pad, pad);
        binding.imgAvatar.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        binding.imgAvatar.setImageResource(R.drawable.ic_paw);
        ImageViewCompat.setImageTintList(
                binding.imgAvatar,
                ColorStateList.valueOf(ContextCompat.getColor(this, R.color.icon_cream))
        );
    }

    private void showPhotoAvatar(Bitmap bitmap) {
        binding.imgAvatar.setPadding(0, 0, 0, 0);
        binding.imgAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ImageViewCompat.setImageTintList(binding.imgAvatar, null);
        binding.imgAvatar.setImageBitmap(bitmap);
    }

    private void renderRecords(List<PetRecord> records) {
        boolean empty = (records == null || records.isEmpty());
        binding.txtEmptyRecords.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.listRecords.setVisibility(empty ? View.GONE : View.VISIBLE);
        recordAdapter.setItems(records);
        if (pendingEditRecordId > 0 && records != null) {
            long targetId = pendingEditRecordId;
            pendingEditRecordId = -1L;
            for (PetRecord r : records) {
                if (r.id == targetId) {
                    showRecordDialog(r);
                    break;
                }
            }
        }
    }

    private void showRecordDialog(@Nullable PetRecord editing) {
        boolean isEdit = (editing != null);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_record, null);
        RadioGroup rgType = dialogView.findViewById(R.id.rg_record_type);
        TextInputLayout boxTitle = dialogView.findViewById(R.id.box_record_title);
        TextInputLayout boxValue = dialogView.findViewById(R.id.box_record_value);
        TextInputEditText inputTitle = dialogView.findViewById(R.id.input_record_title);
        TextInputEditText inputValue = dialogView.findViewById(R.id.input_record_value);
        TextInputEditText inputDate = dialogView.findViewById(R.id.input_record_date);
        TextInputEditText inputNote = dialogView.findViewById(R.id.input_record_note);
        TextView txtError = dialogView.findViewById(R.id.txt_record_error);

        final Calendar selectedDate = Calendar.getInstance();
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);

        Runnable applyTypeUi = () -> {
            int checkedId = rgType.getCheckedRadioButtonId();
            boolean isWeight = (checkedId == R.id.rb_type_weight);
            if (isWeight) {
                boxValue.setVisibility(View.VISIBLE);
                boxTitle.setHint("标题（如：例行称重、体重记录）");
            } else {
                boxValue.setVisibility(View.GONE);
                if (checkedId == R.id.rb_type_vaccine) {
                    boxTitle.setHint("标题（如：第 2 针猫三联、狂犬疫苗）");
                } else if (checkedId == R.id.rb_type_deworm) {
                    boxTitle.setHint("标题（如：体内外驱虫、大宠爱）");
                } else if (checkedId == R.id.rb_type_vet) {
                    boxTitle.setHint("标题（如：例行体检、洗牙）");
                } else {
                    boxTitle.setHint("标题（如：第一次剪指甲、换粮记录）");
                }
            }
        };

        if (isEdit) {
            rgType.check(radioIdForType(editing.type));
            selectedDate.setTimeInMillis(editing.happenAt > 0 ? editing.happenAt : System.currentTimeMillis());
            inputDate.setText(dateFmt.format(new Date(selectedDate.getTimeInMillis())));
            inputTitle.setText(editing.title == null ? "" : editing.title);
            if (editing.type == PetRecord.TYPE_WEIGHT && editing.value != null) {
                inputValue.setText(String.format(Locale.US, "%.1f", editing.value));
            }
            inputNote.setText(editing.note == null ? "" : editing.note);
            applyTypeUi.run();
        } else {
            inputDate.setText(dateFmt.format(new Date(selectedDate.getTimeInMillis())));
            inputTitle.setText(R.string.record_default_weight_title);
            applyTypeUi.run();
        }

        rgType.setOnCheckedChangeListener((group, checkedId) -> {
            String current = text(inputTitle.getText());
            String defaultWeight = getString(R.string.record_default_weight_title);
            boolean isWeight = (checkedId == R.id.rb_type_weight);
            if (isWeight) {
                if (!isEdit && TextUtils.isEmpty(current)) {
                    inputTitle.setText(defaultWeight);
                }
            } else {
                // 切到非体重类型时清空并隐藏体重数值框，避免残留体重数字
                inputValue.setText("");
                inputValue.clearFocus();
                if (defaultWeight.equals(current)) {
                    inputTitle.setText("");
                }
            }
            applyTypeUi.run();
            txtError.setVisibility(View.GONE);
        });

        inputDate.setOnClickListener(v -> {
            DatePickerDialog picker = new DatePickerDialog(
                    this,
                    (view, year, month, dayOfMonth) -> {
                        selectedDate.set(Calendar.YEAR, year);
                        selectedDate.set(Calendar.MONTH, month);
                        selectedDate.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                        inputDate.setText(dateFmt.format(new Date(selectedDate.getTimeInMillis())));
                    },
                    selectedDate.get(Calendar.YEAR),
                    selectedDate.get(Calendar.MONTH),
                    selectedDate.get(Calendar.DAY_OF_MONTH)
            );
            picker.show();
        });

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(isEdit ? R.string.record_dialog_title_edit : R.string.record_dialog_title)
                .setView(dialogView)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(isEdit ? R.string.record_dialog_save_edit : R.string.record_dialog_save, null);
        if (isEdit) {
            builder.setNeutralButton(R.string.pet_detail_delete, (d, which) -> confirmDeleteRecord(editing));
        }
        AlertDialog dialog = builder.create();

        dialog.setOnShowListener(d -> {
            Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnCancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            Button btnDelete = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            btnSave.setTextColor(ContextCompat.getColor(this, R.color.primary_deep));
            if (btnCancel != null) {
                btnCancel.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
            }
            if (btnDelete != null) {
                btnDelete.setTextColor(ContextCompat.getColor(this, R.color.error));
            }
            btnSave.setOnClickListener(v -> {
                txtError.setVisibility(View.GONE);
                String title = text(inputTitle.getText());
                if (TextUtils.isEmpty(title)) {
                    txtError.setText(R.string.record_error_title_empty);
                    txtError.setVisibility(View.VISIBLE);
                    return;
                }

                int recordType = selectedRecordType(rgType.getCheckedRadioButtonId());
                Double parsedVal = null;
                if (recordType == PetRecord.TYPE_WEIGHT) {
                    String valStr = text(inputValue.getText());
                    if (!TextUtils.isEmpty(valStr)) {
                        try {
                            parsedVal = Double.parseDouble(valStr);
                        } catch (NumberFormatException e) {
                            txtError.setText(R.string.record_error_value_invalid);
                            txtError.setVisibility(View.VISIBLE);
                            return;
                        }
                    }
                }

                PetRecord record = isEdit ? editing : new PetRecord();
                int oldType = isEdit ? editing.type : -1;
                record.petId = petId;
                record.type = recordType;
                record.title = title;
                record.value = parsedVal;
                record.note = text(inputNote.getText());
                record.happenAt = selectedDate.getTimeInMillis();
                if (!isEdit && session.isLoggedIn()) {
                    record.authorName = session.nickname();
                }

                btnSave.setEnabled(false);
                long ownerId = session.isLoggedIn()
                        ? session.userId()
                        : (currentPet != null ? currentPet.ownerId : 0L);
                Pet petSnapshot = currentPet;
                DbExecutor.run(() -> {
                    boolean ok;
                    SharedSyncManager.SyncResult syncRes = null;
                    if (petSnapshot != null && petSnapshot.isShared && petSnapshot.remoteId > 0) {
                        if (isEdit && record.remoteId > 0) {
                            syncRes = SharedSyncManager.pushRecordUpdate(getApplicationContext(), petSnapshot, record);
                        } else if (!isEdit) {
                            syncRes = SharedSyncManager.pushRecordAdd(getApplicationContext(), petSnapshot, record);
                        }
                    }
                    if (syncRes != null && syncRes.ok) {
                        ok = true;
                    } else if (syncRes != null && syncRes.denied) {
                        // 服务端明确拒绝（如改别人的记录）：不回退本地保存，避免本地和云端对不上
                        ok = false;
                    } else {
                        if (isEdit) {
                            ok = recordDao.update(record) > 0;
                        } else {
                            ok = recordDao.insert(record) > 0;
                        }
                        if (ok && petSnapshot != null
                                && (record.type == PetRecord.TYPE_WEIGHT || oldType == PetRecord.TYPE_WEIGHT)) {
                            Double latestWeight = recordDao.queryLatestWeight(petId);
                            if (latestWeight != null) {
                                petSnapshot.weightKg = latestWeight;
                                petDao.update(petSnapshot);
                            }
                        }
                    }
                    List<GrowthBadge> newlyUnlocked = null;
                    int totalRecords = 0;
                    if (ok && !isEdit && ownerId > 0) {
                        totalRecords = recordDao.countByOwner(ownerId);
                        newlyUnlocked = badgeDao.checkAndUnlock(ownerId, totalRecords);
                    }
                    return new RecordSaveResult(ok, totalRecords, newlyUnlocked, syncRes);
                }, saveRes -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (saveRes != null && saveRes.syncRes != null && saveRes.syncRes.denied) {
                        Toast.makeText(this, saveRes.syncRes.message, Toast.LENGTH_LONG).show();
                        btnSave.setEnabled(true);
                        return;
                    }
                    dialog.dismiss();
                    if (saveRes != null && saveRes.ok) {
                        if (saveRes.syncRes != null && saveRes.syncRes.ok) {
                            sharedMembers = saveRes.syncRes.memberNames;
                            sharedActivities = saveRes.syncRes.activities;
                        }
                        setResult(RESULT_OK);
                        if (saveRes.syncRes != null && !saveRes.syncRes.ok) {
                            Toast.makeText(this, R.string.shared_saved_local_pending,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(
                                    this,
                                    isEdit ? R.string.record_updated : R.string.record_saved,
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                        loadData();
                        if (saveRes.newlyUnlocked != null && !saveRes.newlyUnlocked.isEmpty()) {
                            BadgeUnlockDialog.showQueue(this, saveRes.newlyUnlocked, saveRes.totalRecords);
                        }
                    }
                });
            });
        });

        dialog.show();
    }

    private int radioIdForType(int type) {
        if (type == PetRecord.TYPE_VACCINE) {
            return R.id.rb_type_vaccine;
        }
        if (type == PetRecord.TYPE_DEWORM) {
            return R.id.rb_type_deworm;
        }
        if (type == PetRecord.TYPE_VET) {
            return R.id.rb_type_vet;
        }
        if (type == PetRecord.TYPE_NOTE) {
            return R.id.rb_type_note;
        }
        return R.id.rb_type_weight;
    }

    private int selectedRecordType(int checkedId) {
        if (checkedId == R.id.rb_type_vaccine) {
            return PetRecord.TYPE_VACCINE;
        }
        if (checkedId == R.id.rb_type_deworm) {
            return PetRecord.TYPE_DEWORM;
        }
        if (checkedId == R.id.rb_type_vet) {
            return PetRecord.TYPE_VET;
        }
        if (checkedId == R.id.rb_type_note) {
            return PetRecord.TYPE_NOTE;
        }
        return PetRecord.TYPE_WEIGHT;
    }

    private void confirmDeletePet() {
        if (currentPet == null) {
            return;
        }
        boolean shared = currentPet.isShared && currentPet.remoteId > 0;
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_delete_pet_title)
                .setMessage(getString(shared
                        ? R.string.dialog_delete_shared_pet_msg
                        : R.string.dialog_delete_pet_msg, currentPet.name))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) -> deleteCurrentPet())
                .show();
    }

    private void deleteCurrentPet() {
        Pet petSnapshot = currentPet;
        DbExecutor.run(() -> {
            if (petSnapshot != null && petSnapshot.isShared && petSnapshot.remoteId > 0) {
                SharedSyncManager.SyncResult leave =
                        SharedSyncManager.leaveSharing(getApplicationContext(), petSnapshot);
                if (!leave.ok) {
                    return leave;
                }
            }
            SharedSyncManager.deleteLocalPet(getApplicationContext(), petId);
            return null;
        }, leave -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (leave != null && !leave.ok) {
                Toast.makeText(this, R.string.shared_leave_failed, Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this, R.string.pet_deleted, Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        });
    }

    private void confirmDeleteRecord(PetRecord record) {
        Pet petSnapshot = currentPet;
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_delete_record_title)
                .setMessage(getString(R.string.dialog_delete_record_msg, record.title))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) ->
                        DbExecutor.run(() -> {
                            SharedSyncManager.SyncResult syncRes = null;
                            if (petSnapshot != null && petSnapshot.isShared
                                    && petSnapshot.remoteId > 0 && record.remoteId > 0) {
                                syncRes = SharedSyncManager.pushRecordDelete(
                                        getApplicationContext(), petSnapshot, record);
                            }
                            if (syncRes == null) {
                                recordDao.deleteById(record.id);
                            } else if (!syncRes.ok && !syncRes.denied) {
                                recordDao.deleteById(record.id);
                            }
                            return syncRes;
                        }, syncRes -> {
                            if (!isFinishing() && !isDestroyed()) {
                                if (syncRes != null && syncRes.ok) {
                                    sharedMembers = syncRes.memberNames;
                                    sharedActivities = syncRes.activities;
                                }
                                if (syncRes != null && syncRes.denied) {
                                    Toast.makeText(this, syncRes.message, Toast.LENGTH_LONG).show();
                                } else if (syncRes != null && !syncRes.ok) {
                                    Toast.makeText(this, R.string.shared_delete_local_only,
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(this, R.string.record_deleted, Toast.LENGTH_SHORT).show();
                                }
                                loadData();
                            }
                        }))
                .show();
    }

    private static String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static final class DetailData {
        final Pet pet;
        final List<PetRecord> records;

        DetailData(Pet pet, List<PetRecord> records) {
            this.pet = pet;
            this.records = records;
        }
    }

    private static final class RecordSaveResult {
        final boolean ok;
        final int totalRecords;
        final List<GrowthBadge> newlyUnlocked;
        final SharedSyncManager.SyncResult syncRes;

        RecordSaveResult(boolean ok, int totalRecords, List<GrowthBadge> newlyUnlocked,
                         SharedSyncManager.SyncResult syncRes) {
            this.ok = ok;
            this.totalRecords = totalRecords;
            this.newlyUnlocked = newlyUnlocked;
            this.syncRes = syncRes;
        }
    }

    private static final class SyncDetailBundle {
        final SharedSyncManager.SyncResult sync;
        final Pet pet;
        final List<PetRecord> records;

        SyncDetailBundle(SharedSyncManager.SyncResult sync, Pet pet, List<PetRecord> records) {
            this.sync = sync;
            this.pet = pet;
            this.records = records;
        }
    }
}
