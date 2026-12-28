package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.PetRecord;

import java.util.ArrayList;
import java.util.List;

/**
 * 成长记录数据访问层（对应教材 6.5 SQLite CRUD）。
 *
 * 边界：纯 SQL 操作，所有 Cursor 用 try-with-resources 关闭。
 */
public class RecordDao {

    private final PetDbHelper dbHelper;

    public RecordDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public long insert(PetRecord record) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        long now = System.currentTimeMillis();
        if (record.happenAt <= 0) {
            record.happenAt = now;
        }
        record.createdAt = now;

        ContentValues values = new ContentValues();
        values.put("pet_id", record.petId);
        values.put("remote_id", record.remoteId);
        values.put("author_name", record.authorName);
        values.put("type", record.type);
        values.put("title", record.title);
        values.put("note", record.note);
        if (record.value != null) {
            values.put("value", record.value);
        } else {
            values.putNull("value");
        }
        values.put("happen_at", record.happenAt);
        values.put("created_at", record.createdAt);

        long id = db.insert(PetDbHelper.TABLE_RECORDS, null, values);
        record.id = id;
        return id;
    }

    public int update(PetRecord record) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("type", record.type);
        values.put("title", record.title);
        values.put("note", record.note);
        if (record.value != null) {
            values.put("value", record.value);
        } else {
            values.putNull("value");
        }
        values.put("happen_at", record.happenAt);
        return db.update(
                PetDbHelper.TABLE_RECORDS,
                values,
                "_id = ?",
                new String[]{String.valueOf(record.id)}
        );
    }

    public int updateRemoteId(long localId, long remoteId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("remote_id", remoteId);
        return db.update(PetDbHelper.TABLE_RECORDS, values, "_id = ?", new String[]{String.valueOf(localId)});
    }

    public void replaceByPet(long petId, List<PetRecord> remoteRecords) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            // 只替换已同步记录；remote_id<=0 是断网时本地新增、还没补推的，绝不能被同步冲掉
            db.delete(PetDbHelper.TABLE_RECORDS, "pet_id = ? AND remote_id > 0",
                    new String[]{String.valueOf(petId)});
            if (remoteRecords != null) {
                for (PetRecord r : remoteRecords) {
                    ContentValues values = new ContentValues();
                    values.put("pet_id", petId);
                    values.put("remote_id", r.remoteId);
                    values.put("author_name", r.authorName);
                    values.put("type", r.type);
                    values.put("title", r.title);
                    values.put("note", r.note);
                    if (r.value != null) {
                        values.put("value", r.value);
                    } else {
                        values.putNull("value");
                    }
                    values.put("happen_at", r.happenAt > 0 ? r.happenAt : System.currentTimeMillis());
                    values.put("created_at", r.createdAt > 0 ? r.createdAt : System.currentTimeMillis());
                    db.insert(PetDbHelper.TABLE_RECORDS, null, values);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** 查询指定宠物最近一条有效体重记录，用于新增/修改/删除体重记录后同步宠物最新体重。 */
    public Double queryLatestWeight(long petId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.query(
                PetDbHelper.TABLE_RECORDS,
                new String[]{"value"},
                "pet_id = ? AND type = ? AND value IS NOT NULL",
                new String[]{String.valueOf(petId), String.valueOf(PetRecord.TYPE_WEIGHT)},
                null,
                null,
                "happen_at DESC, _id DESC",
                "1"
        )) {
            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getDouble(0);
            }
        }
        return null;
    }

    /** 统计当前账号下所有宠物的成长记录总条数（供成长徽章判定使用）。 */
    public int countByOwner(long ownerId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT COUNT(*) FROM " + PetDbHelper.TABLE_RECORDS + " r "
                + "INNER JOIN " + PetDbHelper.TABLE_PETS + " p ON r.pet_id = p._id "
                + "WHERE p.owner_id = ?";
        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(ownerId)})) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0);
            }
        }
        return 0;
    }

    public int deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(
                PetDbHelper.TABLE_RECORDS,
                "_id = ?",
                new String[]{String.valueOf(id)}
        );
    }

    public int deleteByPetId(long petId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(
                PetDbHelper.TABLE_RECORDS,
                "pet_id = ?",
                new String[]{String.valueOf(petId)}
        );
    }

    public List<PetRecord> queryByPet(long petId) {
        List<PetRecord> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.query(
                PetDbHelper.TABLE_RECORDS,
                null,
                "pet_id = ?",
                new String[]{String.valueOf(petId)},
                null,
                null,
                "happen_at DESC, _id DESC"
        )) {
            while (cursor.moveToNext()) {
                list.add(fromCursor(cursor, false));
            }
        }
        return list;
    }

    public List<PetRecord> queryAllByOwner(long ownerId) {
        List<PetRecord> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT r._id, r.pet_id, r.remote_id, r.author_name, r.type, r.title, r.note, r.value, r.happen_at, r.created_at, p.name AS pet_name "
                + "FROM " + PetDbHelper.TABLE_RECORDS + " r "
                + "INNER JOIN " + PetDbHelper.TABLE_PETS + " p ON r.pet_id = p._id "
                + "WHERE p.owner_id = ? "
                + "ORDER BY r.happen_at DESC, r._id DESC";
        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(ownerId)})) {
            while (cursor.moveToNext()) {
                list.add(fromCursor(cursor, true));
            }
        }
        return list;
    }

    private PetRecord fromCursor(Cursor c, boolean includePetName) {
        PetRecord record = new PetRecord();
        record.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        record.petId = c.getLong(c.getColumnIndexOrThrow("pet_id"));
        int remoteIdx = c.getColumnIndex("remote_id");
        record.remoteId = remoteIdx >= 0 ? c.getLong(remoteIdx) : 0L;
        int authorIdx = c.getColumnIndex("author_name");
        record.authorName = authorIdx >= 0 ? c.getString(authorIdx) : null;
        record.type = c.getInt(c.getColumnIndexOrThrow("type"));
        record.title = c.getString(c.getColumnIndexOrThrow("title"));
        record.note = c.getString(c.getColumnIndexOrThrow("note"));
        int valIdx = c.getColumnIndexOrThrow("value");
        record.value = c.isNull(valIdx) ? null : c.getDouble(valIdx);
        record.happenAt = c.getLong(c.getColumnIndexOrThrow("happen_at"));
        record.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        if (includePetName) {
            record.petName = c.getString(c.getColumnIndexOrThrow("pet_name"));
        }
        return record;
    }
}
