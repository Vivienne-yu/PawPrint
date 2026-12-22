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
        String sql = "SELECT r._id, r.pet_id, r.type, r.title, r.note, r.value, r.happen_at, r.created_at, p.name AS pet_name "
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
