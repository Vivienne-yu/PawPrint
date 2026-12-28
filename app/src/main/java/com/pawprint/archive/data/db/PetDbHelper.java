package com.pawprint.archive.data.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * 本地 SQLite 建库与升级管理（对应教材 6.5 SQLiteOpenHelper）。
 *
 * 边界：
 * - 只管建表、建索引与版本升级，不写业务查询，不做网络请求；
 * - 宠物档案与成长记录以本库为唯一真源，断网也能完整读写。
 */
public class PetDbHelper extends SQLiteOpenHelper {

    public static final String DB_NAME = "pawprint.db";
    public static final int DB_VERSION = 3;

    public static final String TABLE_PETS = "pets";
    public static final String TABLE_RECORDS = "records";
    public static final String TABLE_REMINDERS = "reminders";
    public static final String TABLE_BADGES = "badges";
    public static final String TABLE_PHOTOS = "pet_photos";
    public static final String TABLE_PHOTO_COMMENTS = "photo_comments";

    private static volatile PetDbHelper instance;

    public static PetDbHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (PetDbHelper.class) {
                if (instance == null) {
                    instance = new PetDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private PetDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_PETS + " ("
                + "_id          INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "owner_id     INTEGER NOT NULL,"
                + "remote_id    INTEGER NOT NULL DEFAULT 0,"
                + "share_code   TEXT,"
                + "is_shared    INTEGER NOT NULL DEFAULT 0,"
                + "member_count INTEGER NOT NULL DEFAULT 1,"
                + "name         TEXT    NOT NULL,"
                + "species      TEXT    NOT NULL,"
                + "breed        TEXT,"
                + "gender       INTEGER NOT NULL DEFAULT 0,"
                + "birthday     TEXT,"
                + "weight_kg    REAL,"
                + "avatar_path  TEXT,"
                + "created_at   INTEGER NOT NULL,"
                + "updated_at   INTEGER NOT NULL"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_RECORDS + " ("
                + "_id         INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "pet_id      INTEGER NOT NULL,"
                + "remote_id   INTEGER NOT NULL DEFAULT 0,"
                + "author_name TEXT,"
                + "type        INTEGER NOT NULL,"
                + "title       TEXT    NOT NULL,"
                + "note        TEXT,"
                + "value       REAL,"
                + "happen_at   INTEGER NOT NULL,"
                + "created_at  INTEGER NOT NULL"
                + ")");

        db.execSQL("CREATE INDEX idx_records_pet ON " + TABLE_RECORDS + "(pet_id, happen_at DESC)");
        createRemindersTable(db);
        createV3Tables(db);
    }

    private void createRemindersTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_REMINDERS + " ("
                + "_id          INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "owner_id     INTEGER NOT NULL,"
                + "pet_id       INTEGER NOT NULL,"
                + "type         INTEGER NOT NULL,"
                + "title        TEXT    NOT NULL,"
                + "next_at      INTEGER NOT NULL,"
                + "repeat_days  INTEGER NOT NULL DEFAULT 0,"
                + "enabled      INTEGER NOT NULL DEFAULT 1,"
                + "notified     INTEGER NOT NULL DEFAULT 0,"
                + "created_at   INTEGER NOT NULL"
                + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reminders_due ON "
                + TABLE_REMINDERS + "(owner_id, enabled, next_at ASC)");
    }

    private void createV3Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_BADGES + " ("
                + "_id         INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "owner_id    INTEGER NOT NULL,"
                + "badge_key   TEXT    NOT NULL,"
                + "unlocked_at INTEGER NOT NULL,"
                + "UNIQUE(owner_id, badge_key)"
                + ")");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_PHOTOS + " ("
                + "_id         INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "remote_id   INTEGER NOT NULL DEFAULT 0,"
                + "pet_id      INTEGER NOT NULL,"
                + "owner_id    INTEGER NOT NULL,"
                + "author_name TEXT,"
                + "local_path  TEXT,"
                + "remote_url  TEXT,"
                + "caption     TEXT,"
                + "created_at  INTEGER NOT NULL"
                + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_photos_pet ON "
                + TABLE_PHOTOS + "(pet_id, created_at DESC)");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_PHOTO_COMMENTS + " ("
                + "_id         INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "remote_id   INTEGER NOT NULL DEFAULT 0,"
                + "photo_id    INTEGER NOT NULL,"
                + "author_id   INTEGER NOT NULL DEFAULT 0,"
                + "author_name TEXT    NOT NULL,"
                + "content     TEXT    NOT NULL,"
                + "created_at  INTEGER NOT NULL"
                + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_photo_comments_photo ON "
                + TABLE_PHOTO_COMMENTS + "(photo_id, created_at ASC)");
    }

    private void addColumnIfMissing(SQLiteDatabase db, String table, String column, String definition) {
        try (android.database.Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (c.moveToNext()) {
                if (column.equalsIgnoreCase(c.getString(1))) {
                    return;
                }
            }
        }
        db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 增量升级：保留用户已有宠物、成长记录与提醒数据
        if (oldVersion < 2) {
            createRemindersTable(db);
        }
        if (oldVersion < 3) {
            addColumnIfMissing(db, TABLE_PETS, "remote_id", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, TABLE_PETS, "share_code", "TEXT");
            addColumnIfMissing(db, TABLE_PETS, "is_shared", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, TABLE_PETS, "member_count", "INTEGER NOT NULL DEFAULT 1");
            addColumnIfMissing(db, TABLE_RECORDS, "remote_id", "INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(db, TABLE_RECORDS, "author_name", "TEXT");
            createV3Tables(db);
        }
    }
}
