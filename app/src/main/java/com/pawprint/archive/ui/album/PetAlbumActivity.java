package com.pawprint.archive.ui.album;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PermissionHelper;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.SharedSyncManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.PhotoDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetPhoto;
import com.pawprint.archive.databinding.ActivityPetAlbumBinding;

import java.io.File;
import java.util.List;

/**
 * 宠物相册网格页：支持拍照 / 系统相册选图上传照片（可选配文）、查看缩略图与留言数、长按删除。
 */
public class PetAlbumActivity extends AppCompatActivity {

    public static final String EXTRA_PET_ID = "extra_pet_id";

    private ActivityPetAlbumBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private PhotoDao photoDao;
    private AlbumPhotoAdapter adapter;

    private long petId = -1L;
    private Pet currentPet;
    private File pendingCameraFile;
    private boolean busy = false;

    private ActivityResultLauncher<Intent> cameraLauncher;
    private ActivityResultLauncher<Intent> galleryLauncher;
    private ActivityResultLauncher<Intent> detailLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPetAlbumBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        petId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);
        if (petId <= 0) {
            finish();
            return;
        }

        session = new SessionManager(this);
        petDao = new PetDao(this);
        photoDao = new PhotoDao(this);
        adapter = new AlbumPhotoAdapter(this);

        registerLaunchers();

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.gridPhotos.setAdapter(adapter);
        binding.btnUploadPhoto.setOnClickListener(v -> showPickSourceDialog());
        binding.btnEmptyUpload.setOnClickListener(v -> showPickSourceDialog());

        binding.gridPhotos.setOnItemClickListener((parent, view, position, id) -> {
            PetPhoto photo = adapter.getItem(position);
            Intent intent = new Intent(this, PhotoDetailActivity.class);
            intent.putExtra(PhotoDetailActivity.EXTRA_PHOTO_ID, photo.id);
            intent.putExtra(PhotoDetailActivity.EXTRA_PET_ID, petId);
            detailLauncher.launch(intent);
        });

        binding.gridPhotos.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDeletePhoto(adapter.getItem(position));
            return true;
        });

        loadData();
    }

    private void registerLaunchers() {
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    File raw = pendingCameraFile;
                    pendingCameraFile = null;
                    if (result.getResultCode() != RESULT_OK || raw == null || !raw.exists()) {
                        if (raw != null) {
                            PhotoStore.deleteFileQuietly(raw.getAbsolutePath());
                        }
                        return;
                    }
                    processCameraPhoto(raw);
                });

        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        processGalleryPhoto(uri);
                    }
                });

        detailLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> loadData());
    }

    protected void loadData() {
        DbExecutor.run(() -> {
            Pet pet = petDao.queryById(petId);
            List<PetPhoto> photos = photoDao.queryByPet(petId);
            return new AlbumData(pet, photos);
        }, data -> {
            if (isFinishing() || isDestroyed() || data == null) {
                return;
            }
            currentPet = data.pet;
            if (currentPet != null) {
                binding.toolbar.setTitle(getString(R.string.album_title_format, currentPet.name));
            }
            renderPhotos(data.photos);
            if (currentPet != null && currentPet.isShared && currentPet.remoteId > 0) {
                DbExecutor.run(() -> {
                    SharedSyncManager.syncPetDetail(getApplicationContext(), petId);
                    return photoDao.queryByPet(petId);
                }, syncedPhotos -> {
                    if (!isFinishing() && !isDestroyed()) {
                        renderPhotos(syncedPhotos);
                    }
                });
            }
        });
    }

    private void renderPhotos(List<PetPhoto> photos) {
        boolean empty = (photos == null || photos.isEmpty());
        binding.groupAlbumEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.gridPhotos.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(photos);
        int count = empty ? 0 : photos.size();
        binding.txtAlbumCount.setText(getString(R.string.album_count_format, count));
    }

    private void showPickSourceDialog() {
        if (busy) {
            return;
        }
        String[] options = new String[]{
                getString(R.string.dialog_avatar_camera),
                getString(R.string.dialog_avatar_gallery)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.album_pick_source_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        if (PermissionHelper.hasCameraPermission(this)) {
                            openCamera();
                        } else {
                            PermissionHelper.requestCameraPermission(this);
                        }
                    } else {
                        if (PermissionHelper.hasGalleryPermission(this)) {
                            openGallery();
                        } else {
                            PermissionHelper.requestGalleryPermission(this);
                        }
                    }
                })
                .show();
    }

    private void openCamera() {
        File tempFile = PhotoStore.createCameraTempFile(this);
        Uri uri = PhotoStore.getFileProviderUri(this, tempFile);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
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

    private void openGallery() {
        Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        pick.setType("image/*");
        try {
            galleryLauncher.launch(pick);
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
                openCamera();
            } else {
                showPermissionDeniedDialog(R.string.dialog_perm_camera_msg);
            }
        } else if (requestCode == PermissionHelper.REQUEST_GALLERY) {
            if (PermissionHelper.isGranted(grantResults)) {
                openGallery();
            } else {
                showPermissionDeniedDialog(R.string.dialog_perm_gallery_msg);
            }
        }
    }

    private void showPermissionDeniedDialog(int messageRes) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_perm_title)
                .setMessage(messageRes)
                .setPositiveButton(R.string.dialog_perm_go_settings, (dialog, which) ->
                        startActivity(PermissionHelper.createAppSettingsIntent(this)))
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void processCameraPhoto(File rawFile) {
        busy = true;
        Toast.makeText(this, R.string.album_photo_processing, Toast.LENGTH_SHORT).show();
        DbExecutor.run(() -> PhotoStore.compressAlbumFromFile(this, rawFile), this::onPhotoCompressed);
    }

    private void processGalleryPhoto(Uri uri) {
        busy = true;
        Toast.makeText(this, R.string.album_photo_processing, Toast.LENGTH_SHORT).show();
        DbExecutor.run(() -> PhotoStore.compressAlbumFromUri(this, uri), this::onPhotoCompressed);
    }

    private void onPhotoCompressed(String savedPath) {
        busy = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (TextUtils.isEmpty(savedPath)) {
            Toast.makeText(this, R.string.album_photo_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        promptCaptionAndSave(savedPath);
    }

    private void promptCaptionAndSave(String savedPath) {
        EditText input = new EditText(this);
        input.setHint(R.string.album_caption_hint);
        input.setSingleLine(false);
        input.setMaxLines(3);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.album_caption_title)
                .setView(box)
                .setNegativeButton(R.string.dialog_cancel, (d, w) -> PhotoStore.deleteFileQuietly(savedPath))
                .setPositiveButton(R.string.album_caption_save, (d, w) -> {
                    String caption = input.getText() == null ? "" : input.getText().toString().trim();
                    savePhotoToDb(savedPath, caption);
                })
                .setOnCancelListener(d -> PhotoStore.deleteFileQuietly(savedPath))
                .show();
    }

    private void savePhotoToDb(String localPath, String caption) {
        Pet petSnapshot = currentPet;
        PetPhoto photo = new PetPhoto();
        photo.petId = petId;
        photo.ownerId = session.isLoggedIn() ? session.userId() : (petSnapshot != null ? petSnapshot.ownerId : 0L);
        photo.authorName = session.isLoggedIn() ? session.nickname() : "铲屎官";
        photo.localPath = localPath;
        photo.caption = caption;
        photo.createdAt = System.currentTimeMillis();

        // 返回码：1=已同步，2=已存本地待补推，-1=服务端拒绝
        final String[] deniedMsg = new String[1];
        DbExecutor.run(() -> {
            if (petSnapshot != null && petSnapshot.isShared && petSnapshot.remoteId > 0) {
                SharedSyncManager.SyncResult sync = SharedSyncManager.pushPhotoAdd(
                        getApplicationContext(), petSnapshot, localPath, caption);
                if (sync != null && sync.ok) {
                    return 1L;
                }
                if (sync != null && sync.denied) {
                    deniedMsg[0] = sync.message;
                    PhotoStore.deleteFileQuietly(localPath);
                    return -1L;
                }
                photoDao.insert(photo);
                return 2L;
            }
            photoDao.insert(photo);
            return 1L;
        }, code -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (code != null && code == -1L) {
                Toast.makeText(this, deniedMsg[0], Toast.LENGTH_LONG).show();
            } else if (code != null && code == 2L) {
                Toast.makeText(this, R.string.shared_saved_local_pending, Toast.LENGTH_LONG).show();
                setResult(RESULT_OK);
                loadData();
            } else if (code != null && code > 0) {
                Toast.makeText(this, R.string.album_photo_uploaded, Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                loadData();
            }
        });
    }

    private void confirmDeletePhoto(PetPhoto photo) {
        Pet petSnapshot = currentPet;
        new AlertDialog.Builder(this)
                .setTitle(R.string.album_delete_title)
                .setMessage(R.string.album_delete_msg)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (dialog, which) ->
                        DbExecutor.run(() -> {
                            SharedSyncManager.SyncResult res = null;
                            if (petSnapshot != null && petSnapshot.isShared
                                    && petSnapshot.remoteId > 0 && photo.remoteId > 0) {
                                res = SharedSyncManager.pushPhotoDelete(
                                        getApplicationContext(), petSnapshot, photo.remoteId);
                            }
                            if (res == null || res.ok || !res.denied) {
                                if (res == null || !res.ok) {
                                    photoDao.deleteById(photo.id);
                                }
                                PhotoStore.deleteFileQuietly(photo.localPath);
                            }
                            return res;
                        }, res -> {
                            if (!isFinishing() && !isDestroyed()) {
                                if (res != null && res.denied) {
                                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                                } else if (res != null && !res.ok) {
                                    Toast.makeText(this, R.string.shared_delete_local_only,
                                            Toast.LENGTH_LONG).show();
                                    setResult(RESULT_OK);
                                    loadData();
                                } else {
                                    Toast.makeText(this, R.string.album_photo_deleted, Toast.LENGTH_SHORT).show();
                                    setResult(RESULT_OK);
                                    loadData();
                                }
                            }
                        }))
                .show();
    }

    private static final class AlbumData {
        final Pet pet;
        final List<PetPhoto> photos;

        AlbumData(Pet pet, List<PetPhoto> photos) {
            this.pet = pet;
            this.photos = photos;
        }
    }
}
