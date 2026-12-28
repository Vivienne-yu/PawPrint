package com.pawprint.archive.ui.album;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.SessionManager;
import com.pawprint.archive.data.SharedSyncManager;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.PhotoCommentDao;
import com.pawprint.archive.data.db.PhotoDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetPhoto;
import com.pawprint.archive.data.model.PhotoComment;
import com.pawprint.archive.databinding.ActivityPhotoDetailBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 宠物照片大图浏览 + 单张照片留言板。
 */
public class PhotoDetailActivity extends AppCompatActivity {

    public static final String EXTRA_PHOTO_ID = "extra_photo_id";
    public static final String EXTRA_PET_ID = "extra_pet_id";

    private ActivityPhotoDetailBinding binding;
    private SessionManager session;
    private PetDao petDao;
    private PhotoDao photoDao;
    private PhotoCommentDao commentDao;
    private PhotoCommentAdapter adapter;

    private long photoId = -1L;
    private long petId = -1L;
    private Pet currentPet;
    private PetPhoto currentPhoto;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPhotoDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        photoId = getIntent().getLongExtra(EXTRA_PHOTO_ID, -1L);
        petId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);
        if (photoId <= 0) {
            finish();
            return;
        }

        session = new SessionManager(this);
        petDao = new PetDao(this);
        photoDao = new PhotoDao(this);
        commentDao = new PhotoCommentDao(this);
        adapter = new PhotoCommentAdapter(this);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.listComments.setAdapter(adapter);
        binding.btnDeletePhoto.setOnClickListener(v -> confirmDeletePhoto());
        binding.btnSendComment.setOnClickListener(v -> sendComment());
        binding.inputComment.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendComment();
                return true;
            }
            return false;
        });
        binding.listComments.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDeleteComment(adapter.getItem(position));
            return true;
        });

        loadData();
    }

    private void loadData() {
        DbExecutor.run(() -> {
            PetPhoto photo = photoDao.queryById(photoId);
            if (photo == null) {
                return null;
            }
            Pet pet = petDao.queryById(petId > 0 ? petId : photo.petId);
            List<PhotoComment> comments = commentDao.queryByPhoto(photoId);
            return new PhotoDetailData(pet, photo, comments);
        }, data -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (data == null || data.photo == null) {
                finish();
                return;
            }
            currentPet = data.pet;
            currentPhoto = data.photo;
            renderPhoto(data.photo);
            renderComments(data.comments);
        });
    }

    private void renderPhoto(PetPhoto photo) {
        if (!TextUtils.isEmpty(photo.caption)) {
            binding.txtPhotoCaption.setText(photo.caption);
            binding.txtPhotoCaption.setVisibility(View.VISIBLE);
        } else {
            binding.txtPhotoCaption.setVisibility(View.GONE);
        }

        String author = TextUtils.isEmpty(photo.authorName) ? "铲屎官" : photo.authorName;
        String timeStr = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                .format(new Date(photo.createdAt));
        binding.txtPhotoMeta.setText(getString(R.string.photo_meta_format, author, timeStr));

        if (!TextUtils.isEmpty(photo.localPath)) {
            int reqPx = Math.round(360 * getResources().getDisplayMetrics().density);
            String path = photo.localPath;
            DbExecutor.run(() -> PhotoStore.loadThumbnail(path, reqPx), bmp -> {
                if (!isFinishing() && !isDestroyed() && bmp != null) {
                    binding.imgFullPhoto.setImageBitmap(bmp);
                }
            });
        }
    }

    private void renderComments(List<PhotoComment> comments) {
        boolean empty = (comments == null || comments.isEmpty());
        int count = empty ? 0 : comments.size();
        binding.txtCommentHeader.setText(getString(R.string.photo_comments_header_format, count));
        binding.txtCommentsEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.listComments.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.setItems(comments);
        if (!empty) {
            binding.listComments.post(() -> binding.listComments.setSelection(count - 1));
        }
    }

    private void sendComment() {
        String content = binding.inputComment.getText() == null
                ? ""
                : binding.inputComment.getText().toString().trim();
        if (TextUtils.isEmpty(content)) {
            Toast.makeText(this, R.string.photo_comment_empty_error, Toast.LENGTH_SHORT).show();
            return;
        }
        PhotoComment comment = new PhotoComment();
        comment.photoId = photoId;
        comment.authorId = session.isLoggedIn() ? session.userId() : 0L;
        comment.authorName = session.isLoggedIn() ? session.nickname() : "铲屎官";
        comment.content = content;
        comment.createdAt = System.currentTimeMillis();

        Pet petSnapshot = currentPet;
        PetPhoto photoSnapshot = currentPhoto;
        binding.btnSendComment.setEnabled(false);
        // 返回码：1=已同步，2=已存本地待补推，-1=服务端拒绝
        final String[] deniedMsg = new String[1];
        DbExecutor.run(() -> {
            if (petSnapshot != null && petSnapshot.isShared && petSnapshot.remoteId > 0
                    && photoSnapshot != null && photoSnapshot.remoteId > 0) {
                SharedSyncManager.SyncResult sync = SharedSyncManager.pushCommentAdd(
                        getApplicationContext(), petSnapshot, photoSnapshot.remoteId, content);
                if (sync != null && sync.ok) {
                    return 1L;
                }
                if (sync != null && sync.denied) {
                    deniedMsg[0] = sync.message;
                    return -1L;
                }
                commentDao.insert(comment);
                return 2L;
            }
            commentDao.insert(comment);
            return 1L;
        }, code -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            binding.btnSendComment.setEnabled(true);
            if (code != null && code == -1L) {
                Toast.makeText(this, deniedMsg[0], Toast.LENGTH_LONG).show();
            } else if (code != null && code > 0) {
                if (code == 2L) {
                    Toast.makeText(this, R.string.shared_saved_local_pending, Toast.LENGTH_LONG).show();
                }
                binding.inputComment.setText("");
                setResult(RESULT_OK);
                loadData();
            }
        });
    }

    private void confirmDeleteComment(PhotoComment comment) {
        Pet petSnapshot = currentPet;
        PetPhoto photoSnapshot = currentPhoto;
        new AlertDialog.Builder(this)
                .setTitle(R.string.photo_comment_delete_title)
                .setMessage(R.string.photo_comment_delete_msg)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (d, w) ->
                        DbExecutor.run(() -> {
                            SharedSyncManager.SyncResult res = null;
                            if (petSnapshot != null && petSnapshot.isShared && petSnapshot.remoteId > 0
                                    && photoSnapshot != null && photoSnapshot.remoteId > 0
                                    && comment.remoteId > 0) {
                                res = SharedSyncManager.pushCommentDelete(
                                        getApplicationContext(), petSnapshot,
                                        photoSnapshot.remoteId, comment.remoteId);
                            }
                            if (res == null || (!res.ok && !res.denied)) {
                                commentDao.deleteById(comment.id);
                            }
                            return res;
                        }, res -> {
                            if (!isFinishing() && !isDestroyed()) {
                                if (res != null && res.denied) {
                                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                                } else if (res != null && !res.ok) {
                                    Toast.makeText(this, R.string.shared_delete_local_only,
                                            Toast.LENGTH_LONG).show();
                                }
                                setResult(RESULT_OK);
                                loadData();
                            }
                        }))
                .show();
    }

    private void confirmDeletePhoto() {
        if (currentPhoto == null) {
            return;
        }
        Pet petSnapshot = currentPet;
        PetPhoto photoSnapshot = currentPhoto;
        new AlertDialog.Builder(this)
                .setTitle(R.string.album_delete_title)
                .setMessage(R.string.album_delete_msg)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_delete_confirm, (d, w) ->
                        DbExecutor.run(() -> {
                            SharedSyncManager.SyncResult res = null;
                            if (petSnapshot != null && petSnapshot.isShared
                                    && petSnapshot.remoteId > 0 && photoSnapshot.remoteId > 0) {
                                res = SharedSyncManager.pushPhotoDelete(
                                        getApplicationContext(), petSnapshot, photoSnapshot.remoteId);
                            }
                            if (res == null || res.ok || !res.denied) {
                                if (res == null || !res.ok) {
                                    photoDao.deleteById(photoSnapshot.id);
                                }
                                PhotoStore.deleteFileQuietly(photoSnapshot.localPath);
                            }
                            return res;
                        }, res -> {
                            if (!isFinishing() && !isDestroyed()) {
                                if (res != null && res.denied) {
                                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(this,
                                            res != null && !res.ok
                                                    ? R.string.shared_delete_local_only
                                                    : R.string.album_photo_deleted,
                                            Toast.LENGTH_LONG).show();
                                    setResult(RESULT_OK);
                                    finish();
                                }
                            }
                        }))
                .show();
    }

    private static final class PhotoDetailData {
        final Pet pet;
        final PetPhoto photo;
        final List<PhotoComment> comments;

        PhotoDetailData(Pet pet, PetPhoto photo, List<PhotoComment> comments) {
            this.pet = pet;
            this.photo = photo;
            this.comments = comments;
        }
    }
}
