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
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.databinding.ActivityPetDetailBinding;
import com.pawprint.archive.ui.card.GrowthCardActivity;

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

    private ActivityPetDetailBinding binding;
    private PetDao petDao;
    private RecordDao recordDao;
    private ReminderDao reminderDao;
    private RecordListAdapter recordAdapter;

    private long petId = -1L;
    private Pet currentPet;

    private ActivityResultLauncher<Intent> editLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPetDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        petId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);
        if (petId <= 0) {
            Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        petDao = new PetDao(this);
        recordDao = new RecordDao(this);
        reminderDao = new ReminderDao(this);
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
        binding.btnEditPet.setOnClickListener(v -> {
            Intent intent = new Intent(this, PetEditActivity.class);
            intent.putExtra(PetEditActivity.EXTRA_PET_ID, petId);
            editLauncher.launch(intent);
        });
        binding.btnDeletePet.setOnClickListener(v -> confirmDeletePet());
        binding.btnAddRecord.setOnClickListener(v -> showAddRecordDialog());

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
            renderRecords(data.records);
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
    }

    private void showAddRecordDialog() {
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
        inputDate.setText(dateFmt.format(new Date(selectedDate.getTimeInMillis())));
        inputTitle.setText(R.string.record_default_weight_title);

        rgType.setOnCheckedChangeListener((group, checkedId) -> {
            String current = text(inputTitle.getText());
            String defaultWeight = getString(R.string.record_default_weight_title);
            boolean isWeight = (checkedId == R.id.rb_type_weight);
            if (isWeight) {
                boxValue.setVisibility(View.VISIBLE);
                boxTitle.setHint("标题（如：例行称重、体重记录）");
                if (TextUtils.isEmpty(current)) {
                    inputTitle.setText(defaultWeight);
                }
            } else {
                // 切到非体重类型时清空并隐藏体重数值框，避免残留体重数字
                inputValue.setText("");
                inputValue.clearFocus();
                boxValue.setVisibility(View.GONE);
                if (defaultWeight.equals(current)) {
                    inputTitle.setText("");
                }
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

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.record_dialog_title)
                .setView(dialogView)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.record_dialog_save, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnCancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnSave.setTextColor(ContextCompat.getColor(this, R.color.primary_deep));
            if (btnCancel != null) {
                btnCancel.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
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

                PetRecord record = new PetRecord();
                record.petId = petId;
                record.type = recordType;
                record.title = title;
                record.value = parsedVal;
                record.note = text(inputNote.getText());
                record.happenAt = selectedDate.getTimeInMillis();

                btnSave.setEnabled(false);
                DbExecutor.run(() -> {
                    long rowId = recordDao.insert(record);
                    // 若新增了带数值的体重记录，同步刷新宠物最新体重
                    if (rowId > 0 && record.type == PetRecord.TYPE_WEIGHT
                            && record.value != null && currentPet != null) {
                        currentPet.weightKg = record.value;
                        petDao.update(currentPet);
                    }
                    return rowId;
                }, rowId -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    dialog.dismiss();
                    if (rowId != null && rowId > 0) {
                        setResult(RESULT_OK);
                        Toast.makeText(this, R.string.record_saved, Toast.LENGTH_SHORT).show();
                        loadData();
                    }
                });
            });
        });

        dialog.show();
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
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_delete_pet_title)
                .setMessage(getString(R.string.dialog_delete_pet_msg, currentPet.name))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) -> deleteCurrentPet())
                .show();
    }

    private void deleteCurrentPet() {
        String avatarToDelete = currentPet != null ? currentPet.avatarPath : null;
        DbExecutor.runVoid(() -> {
            reminderDao.deleteByPetId(petId);
            recordDao.deleteByPetId(petId);
            petDao.deleteById(petId);
            PhotoStore.deleteFileQuietly(avatarToDelete);
        }, () -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            Toast.makeText(this, R.string.pet_deleted, Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        });
    }

    private void confirmDeleteRecord(PetRecord record) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_delete_record_title)
                .setMessage(getString(R.string.dialog_delete_record_msg, record.title))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) ->
                        DbExecutor.runVoid(() -> recordDao.deleteById(record.id), () -> {
                            if (!isFinishing() && !isDestroyed()) {
                                Toast.makeText(this, R.string.record_deleted, Toast.LENGTH_SHORT).show();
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
}
