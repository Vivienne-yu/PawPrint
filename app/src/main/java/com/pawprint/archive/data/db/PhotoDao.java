package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.PetPhoto;

import java.util.ArrayList;
import java.util.List;

/**
 * 宠物相册照片数据访问层。
 */
public class PhotoDao {

    private final PetDbHelper dbHelper;

    public PhotoDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public long insert(PetPhoto photo) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        if (photo.createdAt <= 0) {
            photo.createdAt = System.currentTimeMillis();
        }
        ContentValues cv = new ContentValues();
        cv.put("remote_id", photo.remoteId);
        cv.put("pet_id", photo.petId);
        cv.put("owner_id", photo.ownerId);
        cv.put("author_name", photo.authorName);
        cv.put("local_path", photo.localPath);
        cv.put("remote_url", photo.remoteUrl);
        cv.put("caption", photo.caption);
        cv.put("created_at", photo.createdAt);
        long id = db.insert(PetDbHelper.TABLE_PHOTOS, null, cv);
        photo.id = id;
        return id;
    }

    public int updateRemoteInfo(long id, long remoteId, String remoteUrl) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("remote_id", remoteId);
        if (remoteUrl != null) {
            cv.put("remote_url", remoteUrl);
        }
        return db.update(PetDbHelper.TABLE_PHOTOS, cv, "_id = ?", new String[]{String.valueOf(id)});
    }

    public int updateLocalPath(long id, String localPath) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("local_path", localPath);
        return db.update(PetDbHelper.TABLE_PHOTOS, cv, "_id = ?", new String[]{String.valueOf(id)});
    }

    public PetPhoto queryById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT p.*, (SELECT COUNT(*) FROM " + PetDbHelper.TABLE_PHOTO_COMMENTS
                + " c WHERE c.photo_id = p._id) AS comment_count "
                + "FROM " + PetDbHelper.TABLE_PHOTOS + " p WHERE p._id = ?";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(id)})) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public PetPhoto queryByRemoteId(long petId, long remoteId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT p.*, (SELECT COUNT(*) FROM " + PetDbHelper.TABLE_PHOTO_COMMENTS
                + " c WHERE c.photo_id = p._id) AS comment_count "
                + "FROM " + PetDbHelper.TABLE_PHOTOS + " p WHERE p.pet_id = ? AND p.remote_id = ?";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(petId), String.valueOf(remoteId)})) {
            if (c.moveToFirst()) {
                return fromCursor(c);
            }
        }
        return null;
    }

    public List<PetPhoto> queryByPet(long petId) {
        List<PetPhoto> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT p.*, (SELECT COUNT(*) FROM " + PetDbHelper.TABLE_PHOTO_COMMENTS
                + " c WHERE c.photo_id = p._id) AS comment_count "
                + "FROM " + PetDbHelper.TABLE_PHOTOS + " p "
                + "WHERE p.pet_id = ? "
                + "ORDER BY p.created_at DESC, p._id DESC";
        try (Cursor c = db.rawQuery(sql, new String[]{String.valueOf(petId)})) {
            while (c.moveToNext()) {
                list.add(fromCursor(c));
            }
        }
        return list;
    }

    public int deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.delete(PetDbHelper.TABLE_PHOTO_COMMENTS, "photo_id = ?", new String[]{String.valueOf(id)});
        return db.delete(PetDbHelper.TABLE_PHOTOS, "_id = ?", new String[]{String.valueOf(id)});
    }

    public int deleteByPetId(long petId) {
        List<PetPhoto> photos = queryByPet(petId);
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        for (PetPhoto p : photos) {
            db.delete(PetDbHelper.TABLE_PHOTO_COMMENTS, "photo_id = ?", new String[]{String.valueOf(p.id)});
        }
        return db.delete(PetDbHelper.TABLE_PHOTOS, "pet_id = ?", new String[]{String.valueOf(petId)});
    }

    private PetPhoto fromCursor(Cursor c) {
        PetPhoto p = new PetPhoto();
        p.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        p.remoteId = c.getLong(c.getColumnIndexOrThrow("remote_id"));
        p.petId = c.getLong(c.getColumnIndexOrThrow("pet_id"));
        p.ownerId = c.getLong(c.getColumnIndexOrThrow("owner_id"));
        p.authorName = c.getString(c.getColumnIndexOrThrow("author_name"));
        p.localPath = c.getString(c.getColumnIndexOrThrow("local_path"));
        p.remoteUrl = c.getString(c.getColumnIndexOrThrow("remote_url"));
        p.caption = c.getString(c.getColumnIndexOrThrow("caption"));
        p.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        int cntIdx = c.getColumnIndex("comment_count");
        p.commentCount = cntIdx >= 0 ? c.getInt(cntIdx) : 0;
        return p;
    }
}
