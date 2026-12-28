package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.PhotoComment;

import java.util.ArrayList;
import java.util.List;

/**
 * 宠物照片留言数据访问层。
 */
public class PhotoCommentDao {

    private final PetDbHelper dbHelper;

    public PhotoCommentDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public long insert(PhotoComment comment) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        if (comment.createdAt <= 0) {
            comment.createdAt = System.currentTimeMillis();
        }
        ContentValues cv = new ContentValues();
        cv.put("remote_id", comment.remoteId);
        cv.put("photo_id", comment.photoId);
        cv.put("author_id", comment.authorId);
        cv.put("author_name", comment.authorName);
        cv.put("content", comment.content);
        cv.put("created_at", comment.createdAt);
        long id = db.insert(PetDbHelper.TABLE_PHOTO_COMMENTS, null, cv);
        comment.id = id;
        return id;
    }

    public List<PhotoComment> queryByPhoto(long photoId) {
        List<PhotoComment> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.query(
                PetDbHelper.TABLE_PHOTO_COMMENTS,
                null,
                "photo_id = ?",
                new String[]{String.valueOf(photoId)},
                null,
                null,
                "created_at ASC, _id ASC"
        )) {
            while (c.moveToNext()) {
                list.add(fromCursor(c));
            }
        }
        return list;
    }

    public int deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(PetDbHelper.TABLE_PHOTO_COMMENTS, "_id = ?", new String[]{String.valueOf(id)});
    }

    public void replaceByPhoto(long photoId, List<PhotoComment> comments) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            // 只替换已同步留言；remote_id<=0 是断网时本地新增、还没补推的，绝不能被同步冲掉
            db.delete(PetDbHelper.TABLE_PHOTO_COMMENTS, "photo_id = ? AND remote_id > 0",
                    new String[]{String.valueOf(photoId)});
            if (comments != null) {
                for (PhotoComment item : comments) {
                    item.photoId = photoId;
                    ContentValues cv = new ContentValues();
                    cv.put("remote_id", item.remoteId);
                    cv.put("photo_id", photoId);
                    cv.put("author_id", item.authorId);
                    cv.put("author_name", item.authorName);
                    cv.put("content", item.content);
                    cv.put("created_at", item.createdAt > 0 ? item.createdAt : System.currentTimeMillis());
                    db.insert(PetDbHelper.TABLE_PHOTO_COMMENTS, null, cv);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public int updateRemoteId(long localId, long remoteId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("remote_id", remoteId);
        return db.update(PetDbHelper.TABLE_PHOTO_COMMENTS, cv, "_id = ?",
                new String[]{String.valueOf(localId)});
    }

    private PhotoComment fromCursor(Cursor c) {
        PhotoComment item = new PhotoComment();
        item.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        item.remoteId = c.getLong(c.getColumnIndexOrThrow("remote_id"));
        item.photoId = c.getLong(c.getColumnIndexOrThrow("photo_id"));
        item.authorId = c.getLong(c.getColumnIndexOrThrow("author_id"));
        item.authorName = c.getString(c.getColumnIndexOrThrow("author_name"));
        item.content = c.getString(c.getColumnIndexOrThrow("content"));
        item.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return item;
    }
}
