package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.Pet;

import java.util.ArrayList;
import java.util.List;

/**
 * 宠物档案数据访问层（对应教材 6.5 SQLite CRUD）。
 *
 * 边界：
 * - 只写纯 SQL / ContentValues 操作，不弹 Toast、不跳页面；
 * - 所有 Cursor 使用 try-with-resources 确保关闭；
 * - 按 owner_id 做账号隔离，不越权读取他人宠物。
 */
public class PetDao {

    private final PetDbHelper dbHelper;

    public PetDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public long insert(Pet pet) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        long now = System.currentTimeMillis();
        pet.createdAt = now;
        pet.updatedAt = now;
        long id = db.insert(PetDbHelper.TABLE_PETS, null, toValues(pet, true));
        pet.id = id;
        return id;
    }

    public int update(Pet pet) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        pet.updatedAt = System.currentTimeMillis();
        return db.update(
                PetDbHelper.TABLE_PETS,
                toValues(pet, false),
                "_id = ?",
                new String[]{String.valueOf(pet.id)}
        );
    }

    public int deleteById(long id) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        return db.delete(
                PetDbHelper.TABLE_PETS,
                "_id = ?",
                new String[]{String.valueOf(id)}
        );
    }

    public Pet queryById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.query(
                PetDbHelper.TABLE_PETS,
                null,
                "_id = ?",
                new String[]{String.valueOf(id)},
                null,
                null,
                null
        )) {
            if (cursor.moveToFirst()) {
                return fromCursor(cursor);
            }
            return null;
        }
    }

    public List<Pet> queryAllByOwner(long ownerId) {
        List<Pet> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.query(
                PetDbHelper.TABLE_PETS,
                null,
                "owner_id = ?",
                new String[]{String.valueOf(ownerId)},
                null,
                null,
                "updated_at DESC, _id DESC"
        )) {
            while (cursor.moveToNext()) {
                list.add(fromCursor(cursor));
            }
        }
        return list;
    }

    public Pet queryByRemoteId(long ownerId, long remoteId) {
        if (remoteId <= 0) {
            return null;
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.query(
                PetDbHelper.TABLE_PETS,
                null,
                "owner_id = ? AND remote_id = ?",
                new String[]{String.valueOf(ownerId), String.valueOf(remoteId)},
                null,
                null,
                null
        )) {
            if (cursor.moveToFirst()) {
                return fromCursor(cursor);
            }
            return null;
        }
    }

    public int updateShareMeta(long id, long remoteId, String shareCode, int memberCount) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("remote_id", remoteId);
        cv.put("share_code", shareCode);
        cv.put("is_shared", remoteId > 0 ? 1 : 0);
        cv.put("member_count", Math.max(1, memberCount));
        cv.put("updated_at", System.currentTimeMillis());
        return db.update(PetDbHelper.TABLE_PETS, cv, "_id = ?", new String[]{String.valueOf(id)});
    }

    public int countByOwner(long ownerId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM " + PetDbHelper.TABLE_PETS + " WHERE owner_id = ?",
                new String[]{String.valueOf(ownerId)}
        )) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0);
            }
            return 0;
        }
    }

    private ContentValues toValues(Pet pet, boolean includeCreatedAt) {
        ContentValues values = new ContentValues();
        values.put("owner_id", pet.ownerId);
        values.put("remote_id", pet.remoteId);
        values.put("share_code", pet.shareCode);
        values.put("is_shared", pet.isShared ? 1 : 0);
        values.put("member_count", Math.max(1, pet.memberCount));
        values.put("name", pet.name);
        values.put("species", pet.species);
        values.put("breed", pet.breed);
        values.put("gender", pet.gender);
        values.put("birthday", pet.birthday);
        if (pet.weightKg != null) {
            values.put("weight_kg", pet.weightKg);
        } else {
            values.putNull("weight_kg");
        }
        values.put("avatar_path", pet.avatarPath);
        if (includeCreatedAt) {
            values.put("created_at", pet.createdAt);
        }
        values.put("updated_at", pet.updatedAt);
        return values;
    }

    private Pet fromCursor(Cursor c) {
        Pet pet = new Pet();
        pet.id = c.getLong(c.getColumnIndexOrThrow("_id"));
        pet.ownerId = c.getLong(c.getColumnIndexOrThrow("owner_id"));
        int remoteIdx = c.getColumnIndex("remote_id");
        pet.remoteId = remoteIdx >= 0 ? c.getLong(remoteIdx) : 0L;
        int codeIdx = c.getColumnIndex("share_code");
        pet.shareCode = codeIdx >= 0 ? c.getString(codeIdx) : null;
        int sharedIdx = c.getColumnIndex("is_shared");
        pet.isShared = sharedIdx >= 0 && c.getInt(sharedIdx) == 1;
        int memberIdx = c.getColumnIndex("member_count");
        pet.memberCount = memberIdx >= 0 ? Math.max(1, c.getInt(memberIdx)) : 1;
        pet.name = c.getString(c.getColumnIndexOrThrow("name"));
        pet.species = c.getString(c.getColumnIndexOrThrow("species"));
        pet.breed = c.getString(c.getColumnIndexOrThrow("breed"));
        pet.gender = c.getInt(c.getColumnIndexOrThrow("gender"));
        pet.birthday = c.getString(c.getColumnIndexOrThrow("birthday"));
        int weightIdx = c.getColumnIndexOrThrow("weight_kg");
        pet.weightKg = c.isNull(weightIdx) ? null : c.getDouble(weightIdx);
        pet.avatarPath = c.getString(c.getColumnIndexOrThrow("avatar_path"));
        pet.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        pet.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
        return pet;
    }
}
