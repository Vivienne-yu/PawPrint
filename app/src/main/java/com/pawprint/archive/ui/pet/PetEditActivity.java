package com.pawprint.archive.ui.pet;

import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PermissionHelper;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.SharedSyncManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.databinding.ActivityPetEditBinding;

import java.io.File;
import java.util.Calendar;
import java.util.Locale;

/**
 * 宠物建档 / 编辑页（新建与编辑复用同一页）。
 *
 * 对应教材技术点：
 * - TP12 运行时权限申请（相机 / 相册读图 + 拒绝分支引导设置）
 * - TP15 隐式 Intent（系统相机 ACTION_IMAGE_CAPTURE + FileProvider、系统相册 ACTION_PICK）
 * - TP16 Activity 间数据传递（Intent.getLongExtra + setResult 回传）
 * - TP17 文件存储（头像压缩落盘到应用私有 Pictures/avatars/）
 * - TP18 AlertDialog（头像来源选择、权限拒绝说明）+ DatePickerDialog
 * - TP19 RadioButton / RadioGroup（物种、性别）
 * - TP20 Bitmap 采样与压缩（PhotoStore 防 OOM）
 */
public class PetEditActivity extends AppCompatActivity {

    public static final String EXTRA_PET_ID = "extra_pet_id";

    private ActivityPetEditBinding binding;
    private SessionManager session;
    private PetDao petDao;

    private long editingPetId = -1L;
    private Pet editingPet;
    private String originalAvatarPath;
    private String currentAvatarPath;
    private File pendingCameraFile;
    private boolean savedSuccessfully = false;
    private boolean busy = false;
    private boolean syncingWeight = false;

    private ActivityResultLauncher<Intent> cameraLauncher;
    private ActivityResultLauncher<Intent> galleryLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPetEditBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        session = new SessionManager(this);
        petDao = new PetDao(this);
        editingPetId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);

        registerPhotoLaunchers();

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setTitle(editingPetId > 0
                ? R.string.pet_edit_title_update
                : R.string.pet_edit_title_new);

        showDefaultAvatar();

        binding.boxAvatarPicker.setOnClickListener(v -> showAvatarSourceDialog());
        binding.inputBirthday.setOnClickListener(v -> showBirthdayPicker());
        binding.inputName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!TextUtils.isEmpty(text(s))) {
                    hideError();
                }
            }
        });
        setupWeightSeekBar();
        binding.btnSave.setOnClickListener(v -> savePet());

        if (editingPetId > 0) {
            loadEditingPet(editingPetId);
        }
    }

    private void registerPhotoLaunchers() {
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    File rawFile = pendingCameraFile;
                    pendingCameraFile = null;
                    if (result.getResultCode() != RESULT_OK || rawFile == null || !rawFile.exists()) {
                        if (rawFile != null) {
                            PhotoStore.deleteFileQuietly(rawFile.getAbsolutePath());
                        }
                        return;
                    }
                    compressCameraPhoto(rawFile);
                });

        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        compressGalleryPhoto(uri);
                    }
                });
    }

    private void loadEditingPet(long petId) {
        setBusy(true);
        DbExecutor.run(() -> petDao.queryById(petId), pet -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            setBusy(false);
            if (pet == null) {
                Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            editingPet = pet;
            originalAvatarPath = pet.avatarPath;
            currentAvatarPath = pet.avatarPath;
            fillForm(pet);
        });
    }

    private void fillForm(Pet pet) {
        binding.inputName.setText(pet.name);
        binding.inputBreed.setText(pet.breed == null ? "" : pet.breed);
        binding.inputBirthday.setText(pet.birthday == null ? "" : pet.birthday);
        if (pet.weightKg != null) {
            binding.inputWeight.setText(String.format(Locale.CHINA, "%.1f", pet.weightKg));
            syncSeekBarFromWeight(pet.weightKg);
        }

        if (getString(R.string.pet_species_dog).equals(pet.species)) {
            binding.rbSpeciesDog.setChecked(true);
        } else if (getString(R.string.pet_species_other).equals(pet.species)) {
            binding.rbSpeciesOther.setChecked(true);
        } else {
            binding.rbSpeciesCat.setChecked(true);
        }

        if (pet.gender == Pet.GENDER_MALE) {
            binding.rbGenderMale.setChecked(true);
        } else if (pet.gender == Pet.GENDER_FEMALE) {
            binding.rbGenderFemale.setChecked(true);
        } else {
            binding.rbGenderUnknown.setChecked(true);
        }

        if (!TextUtils.isEmpty(pet.avatarPath)) {
            loadAvatarPreview(pet.avatarPath);
        }
    }

    /** AlertDialog 选择头像来源（对应教材 2.5 对话框）。 */
    private void showAvatarSourceDialog() {
        if (busy) {
            return;
        }
        String[] options = new String[]{
                getString(R.string.dialog_avatar_camera),
                getString(R.string.dialog_avatar_gallery)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_avatar_source_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        requestOrOpenCamera();
                    } else {
                        requestOrOpenGallery();
                    }
                })
                .show();
    }

    private void requestOrOpenCamera() {
        if (PermissionHelper.hasCameraPermission(this)) {
            openSystemCamera();
        } else {
            PermissionHelper.requestCameraPermission(this);
        }
    }

    private void requestOrOpenGallery() {
        if (PermissionHelper.hasGalleryPermission(this)) {
            openSystemGallery();
        } else {
            PermissionHelper.requestGalleryPermission(this);
        }
    }

    /** 隐式 Intent 启动系统相机 + FileProvider 输出原图（对应教材 3.2.3）。 */
    private void openSystemCamera() {
        File tempFile = PhotoStore.createCameraTempFile(this);
        Uri outputUri = PhotoStore.getFileProviderUri(this, tempFile);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, outputUri);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            pendingCameraFile = tempFile;
            cameraLauncher.launch(intent);
        } catch (ActivityNotFoundException e) {
            pendingCameraFile = null;
            PhotoStore.deleteFileQuietly(tempFile.getAbsolutePath());
            Toast.makeText(this, R.string.pet_camera_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    /** 隐式 Intent 打开系统相册（对应教材 3.2.3）。 */
    private void openSystemGallery() {
        Intent pickIntent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        pickIntent.setType("image/*");
        try {
            galleryLauncher.launch(pickIntent);
        } catch (ActivityNotFoundException e) {
            Intent getContent = new Intent(Intent.ACTION_GET_CONTENT);
            getContent.setType("image/*");
            galleryLauncher.launch(getContent);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PermissionHelper.REQUEST_CAMERA) {
            if (PermissionHelper.isGranted(grantResults)) {
                openSystemCamera();
            } else {
                showPermissionDeniedDialog(R.string.dialog_perm_camera_msg);
            }
        } else if (requestCode == PermissionHelper.REQUEST_GALLERY) {
            if (PermissionHelper.isGranted(grantResults)) {
                openSystemGallery();
            } else {
                showPermissionDeniedDialog(R.string.dialog_perm_gallery_msg);
            }
        }
    }

    /** 权限被拒后的说明与设置引导对话框（M2-04 必测分支）。 */
    private void showPermissionDeniedDialog(int messageRes) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_perm_title)
                .setMessage(messageRes)
                .setPositiveButton(R.string.dialog_perm_go_settings, (dialog, which) ->
                        startActivity(PermissionHelper.createAppSettingsIntent(this)))
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void compressCameraPhoto(File rawFile) {
        setBusy(true);
        binding.txtAvatarTip.setText(R.string.pet_edit_avatar_processing);
        DbExecutor.run(() -> PhotoStore.compressAndSaveFromFile(this, rawFile), this::onAvatarCompressed);
    }

    private void compressGalleryPhoto(Uri sourceUri) {
        setBusy(true);
        binding.txtAvatarTip.setText(R.string.pet_edit_avatar_processing);
        DbExecutor.run(() -> PhotoStore.compressAndSaveFromUri(this, sourceUri), this::onAvatarCompressed);
    }

    private void onAvatarCompressed(String savedPath) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        setBusy(false);
        binding.txtAvatarTip.setText(R.string.pet_edit_avatar_tip);
        if (TextUtils.isEmpty(savedPath)) {
            Toast.makeText(this, R.string.pet_avatar_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        // 若此前在本页已经新拍/新选过一张未保存头像，清理掉避免孤儿文件
        if (!TextUtils.isEmpty(currentAvatarPath) && !currentAvatarPath.equals(originalAvatarPath)) {
            PhotoStore.deleteFileQuietly(currentAvatarPath);
        }
        currentAvatarPath = savedPath;
        loadAvatarPreview(savedPath);
    }

    private void loadAvatarPreview(String path) {
        int px = Math.round(96 * getResources().getDisplayMetrics().density);
        DbExecutor.run(() -> PhotoStore.loadThumbnail(path, px), bitmap -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (bitmap != null) {
                showPhotoAvatar(bitmap);
            } else {
                showDefaultAvatar();
            }
        });
    }

    private void showDefaultAvatar() {
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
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

    /** 体重 SeekBar（0.5 - 50.0 kg，步长 0.1，对应教材 2.3.7 TP28）与输入框双向同步。 */
    private void setupWeightSeekBar() {
        binding.seekWeight.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || syncingWeight) {
                    return;
                }
                double kg = 0.5 + progress * 0.1;
                syncingWeight = true;
                binding.inputWeight.setText(String.format(Locale.CHINA, "%.1f", kg));
                binding.txtWeightSliderLabel.setText(
                        getString(R.string.pet_edit_seekbar_label_format, kg));
                syncingWeight = false;
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        binding.inputWeight.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (syncingWeight) {
                    return;
                }
                String str = text(s);
                if (TextUtils.isEmpty(str)) {
                    binding.txtWeightSliderLabel.setText(R.string.pet_edit_seekbar_unset);
                    return;
                }
                try {
                    double kg = Double.parseDouble(str);
                    syncSeekBarFromWeight(kg);
                } catch (NumberFormatException ignored) {
                    // 等待用户输入完整数字
                }
            }
        });
    }

    private void syncSeekBarFromWeight(double kg) {
        syncingWeight = true;
        int clampedProgress = Math.max(0, Math.min(495, (int) Math.round((kg - 0.5) * 10.0)));
        binding.seekWeight.setProgress(clampedProgress);
        binding.txtWeightSliderLabel.setText(getString(R.string.pet_edit_seekbar_label_format, kg));
        syncingWeight = false;
    }

    private void showBirthdayPicker() {
        Calendar cal = Calendar.getInstance();
        String existing = text(binding.inputBirthday.getText());
        if (existing.matches("\\d{4}-\\d{2}-\\d{2}")) {
            String[] parts = existing.split("-");
            try {
                cal.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]));
            } catch (NumberFormatException ignored) {
                // 使用今天作为默认值
            }
        }
        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> binding.inputBirthday.setText(
                        String.format(Locale.CHINA, "%04d-%02d-%02d", year, month + 1, dayOfMonth)),
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void savePet() {
        if (busy) {
            return;
        }
        hideError();

        String name = text(binding.inputName.getText());
        if (TextUtils.isEmpty(name)) {
            showError(getString(R.string.pet_edit_error_name_empty));
            return;
        }

        String weightStr = text(binding.inputWeight.getText());
        Double weightKg = null;
        if (!TextUtils.isEmpty(weightStr)) {
            try {
                double parsed = Double.parseDouble(weightStr);
                if (parsed <= 0 || parsed > 200) {
                    showError(getString(R.string.pet_edit_error_weight_invalid));
                    return;
                }
                weightKg = parsed;
            } catch (NumberFormatException e) {
                showError(getString(R.string.pet_edit_error_weight_invalid));
                return;
            }
        }

        Pet pet = (editingPet != null) ? editingPet : new Pet();
        pet.ownerId = session.userId();
        pet.name = name;
        pet.species = selectedSpecies();
        pet.breed = text(binding.inputBreed.getText());
        pet.gender = selectedGender();
        pet.birthday = text(binding.inputBirthday.getText());
        pet.weightKg = weightKg;
        pet.avatarPath = currentAvatarPath;

        String oldPathToClean = (editingPet != null
                && !TextUtils.isEmpty(originalAvatarPath)
                && !originalAvatarPath.equals(currentAvatarPath))
                ? originalAvatarPath
                : null;

        boolean avatarChanged = !TextUtils.equals(originalAvatarPath, currentAvatarPath);
        setBusy(true);
        // 返回码：>0 宠物 id；-1 本地保存失败；-2 服务端拒绝（无权限）；-3 已存本地但没同步上
        final String[] syncMsg = new String[1];
        DbExecutor.run(() -> {
            if (pet.id > 0) {
                boolean syncPending = false;
                if (pet.isShared && pet.remoteId > 0) {
                    SharedSyncManager.SyncResult sync = SharedSyncManager.pushPetUpdate(
                            getApplicationContext(), pet, avatarChanged);
                    if (sync != null && sync.denied) {
                        syncMsg[0] = sync.message;
                        return -2L;
                    }
                    syncPending = (sync != null && !sync.ok);
                }
                int rows = petDao.update(pet);
                if (rows > 0 && oldPathToClean != null) {
                    PhotoStore.deleteFileQuietly(oldPathToClean);
                }
                if (rows <= 0) {
                    return -1L;
                }
                return syncPending ? -3L : pet.id;
            }
            return petDao.insert(pet);
        }, savedId -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            setBusy(false);
            if (savedId != null && savedId == -2L) {
                showError(syncMsg[0]);
                return;
            }
            boolean syncPending = (savedId != null && savedId == -3L);
            if (syncPending) {
                savedId = pet.id;
            }
            if (savedId == null || savedId <= 0) {
                showError(getString(R.string.pet_edit_save_failed));
                return;
            }
            savedSuccessfully = true;
            Toast.makeText(this,
                    syncPending ? R.string.shared_saved_local_pending : R.string.pet_edit_saved,
                    Toast.LENGTH_LONG).show();
            Intent data = new Intent();
            data.putExtra(EXTRA_PET_ID, savedId);
            setResult(RESULT_OK, data);
            finish();
        });
    }

    private String selectedSpecies() {
        int checkedId = binding.rgSpecies.getCheckedRadioButtonId();
        if (checkedId == R.id.rb_species_dog) {
            return getString(R.string.pet_species_dog);
        }
        if (checkedId == R.id.rb_species_other) {
            return getString(R.string.pet_species_other);
        }
        return getString(R.string.pet_species_cat);
    }

    private int selectedGender() {
        int checkedId = binding.rgGender.getCheckedRadioButtonId();
        if (checkedId == R.id.rb_gender_male) {
            return Pet.GENDER_MALE;
        }
        if (checkedId == R.id.rb_gender_female) {
            return Pet.GENDER_FEMALE;
        }
        return Pet.GENDER_UNKNOWN;
    }

    private void setBusy(boolean value) {
        busy = value;
        binding.btnSave.setEnabled(!value);
        binding.boxAvatarPicker.setEnabled(!value);
    }

    private void showError(String msg) {
        binding.txtError.setText(msg);
        binding.txtError.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.txtError.setVisibility(View.GONE);
    }

    private static String text(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!savedSuccessfully
                && !TextUtils.isEmpty(currentAvatarPath)
                && !currentAvatarPath.equals(originalAvatarPath)) {
            PhotoStore.deleteFileQuietly(currentAvatarPath);
        }
    }
}
