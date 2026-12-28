package com.pawprint.archive.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Environment;
import android.text.TextUtils;
import android.util.LruCache;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 宠物头像文件存储与 Bitmap 采样压缩（对应教材 6.2 文件存储 + TP20 压缩防 OOM）。
 *
 * 落盘目录：Android/data/com.pawprint.archive/files/Pictures/avatars/
 * 压缩流程：
 * 1. inJustDecodeBounds=true 读取原图尺寸，不加载像素进内存；
 * 2. 计算 2 的幂次 inSampleSize 做粗采样；
 * 3. 读取 EXIF 方向并修正旋转；
 * 4. 缩放到最长边 <= 800px，以 JPEG 质量 85 落盘（单张通常 < 150KB）。
 */
public final class PhotoStore {

    private static final String DIR_AVATARS = "avatars";
    private static final String DIR_ALBUMS = "albums";
    private static final int MAX_EDGE_PX = 800;
    private static final int ALBUM_MAX_EDGE_PX = 1080;
    private static final int JPEG_QUALITY = 85;

    /** 列表缩略图内存缓存（约 4MB），避免 ListView 滑动重复解码。 */
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(4 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private PhotoStore() {
    }

    public static File getAvatarsDir(Context context) {
        File base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (base == null) {
            base = context.getFilesDir();
        }
        File dir = new File(base, DIR_AVATARS);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File getAlbumsDir(Context context) {
        File base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (base == null) {
            base = context.getFilesDir();
        }
        File dir = new File(base, DIR_ALBUMS);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /** 将字节流直接落盘到相册缓存目录（供共享照片下载后本地缓存）。 */
    public static String saveAlbumBytes(Context context, byte[] bytes, String fileName) throws IOException {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        File out = new File(getAlbumsDir(context), fileName);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(bytes);
            fos.flush();
        }
        return out.getAbsolutePath();
    }

    /** 压缩并保存相册照片（最高 1080px，JPEG 85，落盘 Pictures/albums/）。 */
    public static String compressAlbumFromUri(Context context, Uri sourceUri) throws IOException {
        return compressFromUriToDir(context, sourceUri, getAlbumsDir(context), "album_", ALBUM_MAX_EDGE_PX);
    }

    /** 压缩相机拍下的相册照片并清理原临时文件。 */
    public static String compressAlbumFromFile(Context context, File rawFile) throws IOException {
        return compressFromFileToDir(context, rawFile, getAlbumsDir(context), "album_", ALBUM_MAX_EDGE_PX);
    }

    public static File createCameraTempFile(Context context) {
        return new File(getAvatarsDir(context), "camera_tmp_" + System.currentTimeMillis() + ".jpg");
    }

    public static Uri getFileProviderUri(Context context, File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }

    /**
     * 压缩相册 Uri 指向的图片并保存到应用私有 avatars 目录。
     */
    public static String compressAndSaveFromUri(Context context, Uri sourceUri) throws IOException {
        return compressFromUriToDir(context, sourceUri, getAvatarsDir(context), "pet_", MAX_EDGE_PX);
    }

    private static String compressFromUriToDir(Context context,
                                               Uri sourceUri,
                                               File targetDir,
                                               String prefix,
                                               int maxEdge) throws IOException {
        if (sourceUri == null) {
            return null;
        }

        // 第一步：仅解码边界读取宽高
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) {
                return null;
            }
            BitmapFactory.decodeStream(is, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        // 第二步：按目标最长边计算采样率
        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge, maxEdge);
        decodeOpts.inPreferredConfig = Bitmap.Config.RGB_565;

        Bitmap sampled;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) {
                return null;
            }
            sampled = BitmapFactory.decodeStream(is, null, decodeOpts);
        }
        if (sampled == null) {
            return null;
        }

        int rotation = readExifRotationFromUri(context, sourceUri);
        return saveNormalizedBitmap(targetDir, prefix, maxEdge, sampled, rotation);
    }

    /**
     * 压缩相机拍下的原始临时文件并落盘，成功后删除原临时文件。
     */
    public static String compressAndSaveFromFile(Context context, File rawFile) throws IOException {
        return compressFromFileToDir(context, rawFile, getAvatarsDir(context), "pet_", MAX_EDGE_PX);
    }

    private static String compressFromFileToDir(Context context,
                                                File rawFile,
                                                File targetDir,
                                                String prefix,
                                                int maxEdge) throws IOException {
        if (rawFile == null || !rawFile.exists() || rawFile.length() == 0) {
            return null;
        }
        String rawPath = rawFile.getAbsolutePath();

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(rawPath, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            deleteFileQuietly(rawPath);
            return null;
        }

        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge, maxEdge);
        decodeOpts.inPreferredConfig = Bitmap.Config.RGB_565;

        Bitmap sampled = BitmapFactory.decodeFile(rawPath, decodeOpts);
        if (sampled == null) {
            deleteFileQuietly(rawPath);
            return null;
        }

        int rotation = readExifRotationFromFile(rawPath);
        String savedPath = saveNormalizedBitmap(targetDir, prefix, maxEdge, sampled, rotation);
        deleteFileQuietly(rawPath);
        return savedPath;
    }

    private static String saveNormalizedBitmap(File targetDir,
                                               String prefix,
                                               int maxEdge,
                                               Bitmap sampled,
                                               int rotation) throws IOException {
        Bitmap current = sampled;
        try {
            if (rotation != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(rotation);
                Bitmap rotated = Bitmap.createBitmap(
                        current, 0, 0, current.getWidth(), current.getHeight(), matrix, true);
                if (rotated != current) {
                    current.recycle();
                    current = rotated;
                }
            }

            int width = current.getWidth();
            int height = current.getHeight();
            int longest = Math.max(width, height);
            if (longest > maxEdge) {
                float scale = (float) maxEdge / longest;
                int dstW = Math.max(1, Math.round(width * scale));
                int dstH = Math.max(1, Math.round(height * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(current, dstW, dstH, true);
                if (scaled != current) {
                    current.recycle();
                    current = scaled;
                }
            }

            File outFile = new File(targetDir, prefix + System.currentTimeMillis() + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                current.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
                fos.flush();
            }
            return outFile.getAbsolutePath();
        } finally {
            if (current != null && !current.isRecycled()) {
                current.recycle();
            }
        }
    }

    /** 同步查内存 LruCache，命中则零重绘、零异步闪烁。 */
    public static Bitmap getCachedThumbnail(String path, int reqPx) {
        if (TextUtils.isEmpty(path)) {
            return null;
        }
        Bitmap cached = THUMB_CACHE.get(path + "#" + reqPx);
        return (cached != null && !cached.isRecycled()) ? cached : null;
    }

    /**
     * 安全读取头像缩略图（带 LruCache 缓存 + inSampleSize 采样）。
     */
    public static Bitmap loadThumbnail(String path, int reqPx) {
        if (TextUtils.isEmpty(path)) {
            return null;
        }
        String cacheKey = path + "#" + reqPx;
        Bitmap cached = THUMB_CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        File file = new File(path);
        if (!file.exists()) {
            return null;
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqPx, reqPx);
        Bitmap bmp = BitmapFactory.decodeFile(path, opts);
        if (bmp != null) {
            THUMB_CACHE.put(cacheKey, bmp);
        }
        return bmp;
    }

    public static void deleteFileQuietly(String path) {
        if (TextUtils.isEmpty(path)) {
            return;
        }
        THUMB_CACHE.evictAll();
        File file = new File(path);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static int calculateInSampleSize(int width, int height, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private static int readExifRotationFromUri(Context context, Uri uri) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) {
                return 0;
            }
            ExifInterface exif = new ExifInterface(is);
            return exifToDegrees(exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int readExifRotationFromFile(String path) {
        try {
            ExifInterface exif = new ExifInterface(path);
            return exifToDegrees(exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int exifToDegrees(int orientation) {
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
            return 90;
        }
        if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
            return 180;
        }
        if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
            return 270;
        }
        return 0;
    }
}
