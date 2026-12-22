package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.Reminder;

import java.util.ArrayList;
import java.util.List;

/**
 * 提醒表数据访问层（对应教材 6.5 SQLite CRUD）。
 */
public class ReminderDao {

    private final PetDbHelper dbHelper;

    public ReminderDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public long insert(Reminder reminder) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        reminder.createdAt = System.currentTimeMillis();
        long id = db.insert(PetDbHelper.TABLE_REMINDERS, null, toValues(reminder, true));
        reminder.id = id;
        return id;
    }

    public int update(Reminder reminder) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.update(
                PetDbHelper.TABLE_REMINDERS,
                toValues(reminder, false),
                "_id = ?",
                new String[]{String.valueOf(reminder.id)}
        );
    }

    public int setEnabled(long id, boolean enabled) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("enabled", enabled ? 1 : 0);
        if (enabled) {
            values.put("notified", 0);
        }
        return db.update(
                PetDbHelper.TABLE_REMINDERS,
                values,
                "_id = ?",
                new String[]{String.valueOf(id)}
        );
    }

    public int markTriggered(Reminder reminder, long nowMs) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues values = new ContentValues();
        if (reminder.repeatDays > 0) {
            long stepMs = reminder.repeatDays * 24L * 60L * 60L * 1000L;
            long next = reminder.nextAt + stepMs;
            while (next <= nowMs) {
                next += stepMs;
            }
            values.put("next_at", next);
            values.put("notified", 0);
            values.put("enabled", 1);
        } else {
            values.put("notified", 1);
        }
        return db.update(
                PetDbHelper.TABLE_REMINDERS,
                values,
                "_id = ?",
                new String[]{String.valueOf(reminder.id)}
        );
    }

    public int deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(
                PetDbHelper.TABLE_REMINDERS,
                "_id = ?",
                new String[]{String.valueOf(id)}
        );
    }

    public int deleteByPetId(long petId) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(
                PetDbHelper.TABLE_REMINDERS,
                "pet_id = ?",
                new String[]{String.valueOf(petId)}
        );
    }

    public Reminder queryById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT r.*, p.name AS pet_name FROM " + PetDbHelper.TABLE_REMINDERS + " r "
                + "LEFT JOIN " + PetDbHelper.TABLE_PETS + " p ON r.pet_id = p._id "
                + "WHERE r._id = ?";
        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(id)})) {
            if (cursor.moveToFirst()) {
                return fromCursor(cursor);
            }
            return null;
        }
    }

    public List<Reminder> queryAllByOwner(long ownerId) {
        List<Reminder> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT r.*, p.name AS pet_name FROM " + PetDbHelper.TABLE_REMINDERS + " r "
                + "INNER JOIN " + PetDbHelper.TABLE_PETS + " p ON r.pet_id = p._id "
                + "WHERE r.owner_id = ? "
                + "ORDER BY r.enabled DESC, r.notified ASC, r.next_at ASC";
        try (Cursor cursor = db.rawQuery(sql, new String[]{String.valueOf(ownerId)})) {
            while (cursor.moveToNext()) {
                list.add(fromCursor(cursor));
            }
        }
        return list;
    }

    public List<Reminder> queryDueReminders(long ownerId, long nowMs) {
        List<Reminder> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT r.*, p.name AS pet_name FROM " + PetDbHelper.TABLE_REMINDERS + " r "
                + "INNER JOIN " + PetDbHelper.TABLE_PETS + " p ON r.pet_id = p._id "
                + "WHERE r.owner_id = ? AND r.enabled = 1 AND r.notified = 0 AND r.next_at <= ? "
                + "ORDER BY r.next_at ASC";
        try (Cursor cursor = db.rawQuery(sql, new String[]{
                String.valueOf(ownerId),
                String.valueOf(nowMs)
        })) {
            while (cursor.moveToNext()) {
                list.add(fromCursor(cursor));
            }
        }
        return list;
    }

    private ContentValues toValues(Reminder r, boolean includeCreatedAt) {
        ContentValues values = new ContentValues();
        values.put("owner_id", r.ownerId);
        values.put("pet_id", r.petId);
        values.put("type", r.type);
        values.put("title", r.title);
        values.put("next_at", r.nextAt);
        values.put("repeat_days", r.repeatDays);
        values.put("enabled", r.enabled ? 1 : 0);
        values.put("notified", r.notified ? 1 : 0);
        if (includeCreatedAt) {
            values.put("created_at", r.createdAt);
        }
        return values;
    }

    private Reminder fromCursor(Cursor c) {
        Reminder r = new Reminder();
        r.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        r.ownerId = c.getLong(c.getColumnIndexOrThrow("owner_id"));
        r.petId = c.getLong(c.getColumnIndexOrThrow("pet_id"));
        r.type = c.getInt(c.getColumnIndexOrThrow("type"));
        r.title = c.getString(c.getColumnIndexOrThrow("title"));
        r.nextAt = c.getLong(c.getColumnIndexOrThrow("next_at"));
        r.repeatDays = c.getInt(c.getColumnIndexOrThrow("repeat_days"));
        r.enabled = c.getInt(c.getColumnIndexOrThrow("enabled")) == 1;
        r.notified = c.getInt(c.getColumnIndexOrThrow("notified")) == 1;
        r.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        int petNameIdx = c.getColumnIndex("pet_name");
        if (petNameIdx >= 0) {
            r.petName = c.getString(petNameIdx);
        }
        return r;
    }
}
