package com.pawprint.archive.ui.card;

import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.pawprint.archive.R;
import com.pawprint.archive.data.PhotoStore;
import com.pawprint.archive.data.db.DbExecutor;
import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.databinding.ActivityGrowthCardBinding;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/**
 * 成长分享卡片预览与保存页（对应 TP26 Canvas 自定义 View + MediaStore 保存到相册）。
 */
public class GrowthCardActivity extends AppCompatActivity {

    public static final String EXTRA_PET_ID = "extra_pet_id";

    private ActivityGrowthCardBinding binding;
    private PetDao petDao;
    private RecordDao recordDao;
    private long petId = -1L;
    private Pet currentPet;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityGrowthCardBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        petId = getIntent().getLongExtra(EXTRA_PET_ID, -1L);
        if (petId <= 0) {
            Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        petDao = new PetDao(this);
        recordDao = new RecordDao(this);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnSaveGallery.setOnClickListener(v -> saveCardToGallery());

        loadCardData();
    }

    private void loadCardData() {
        int avatarPx = Math.round(96 * getResources().getDisplayMetrics().density);
        DbExecutor.run(() -> {
            Pet pet = petDao.queryById(petId);
            if (pet == null) {
                return null;
            }
            List<PetRecord> records = recordDao.queryByPet(petId);
            Bitmap avatar = TextUtils.isEmpty(pet.avatarPath)
                    ? null
                    : PhotoStore.loadThumbnail(pet.avatarPath, avatarPx);
            return new CardBundle(pet, avatar, records);
        }, bundle -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (bundle == null || bundle.pet == null) {
                Toast.makeText(this, R.string.pet_detail_not_found, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            currentPet = bundle.pet;
            binding.growthCardView.setCardData(bundle.pet, bundle.avatar, bundle.records);
        });
    }

    private void saveCardToGallery() {
        if (currentPet == null) {
            return;
        }
        int w = binding.growthCardView.getWidth();
        int h = binding.growthCardView.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        // 在主线程将自定义 View 绘制到离屏 Bitmap（对应 view.draw(canvas)）
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        binding.growthCardView.draw(canvas);

        String fileName = "PawPrint_" + System.currentTimeMillis() + ".png";
        binding.btnSaveGallery.setEnabled(false);

        DbExecutor.run(() -> {
            try {
                return writeBitmapToMediaStore(bitmap, fileName);
            } finally {
                bitmap.recycle();
            }
        }, saved -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            binding.btnSaveGallery.setEnabled(true);
            if (Boolean.TRUE.equals(saved)) {
                Toast.makeText(this, R.string.card_saved_gallery, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.card_save_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean writeBitmapToMediaStore(Bitmap bitmap, String fileName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + File.separator + "PawPrint");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);

            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return false;
            }
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os == null) {
                    return false;
                }
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.flush();
            } catch (IOException e) {
                getContentResolver().delete(uri, null, null);
                return false;
            }

            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            getContentResolver().update(uri, done, null, null);
            return true;
        }

        // Android 9 及以下兜底写入应用 Pictures 目录
        File dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (dir == null) {
            return false;
        }
        File out = new File(dir, fileName);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static final class CardBundle {
        final Pet pet;
        final Bitmap avatar;
        final List<PetRecord> records;

        CardBundle(Pet pet, Bitmap avatar, List<PetRecord> records) {
            this.pet = pet;
            this.avatar = avatar;
            this.records = records;
        }
    }
}
