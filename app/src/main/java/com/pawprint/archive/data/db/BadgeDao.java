package com.pawprint.archive.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.pawprint.archive.data.model.GrowthBadge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 成长徽章持久化层：按账号记录已解锁的徽章，避免重复弹窗。
 */
public class BadgeDao {

    private final PetDbHelper dbHelper;

    public BadgeDao(Context context) {
        this.dbHelper = PetDbHelper.getInstance(context);
    }

    public Map<String, Long> queryUnlockedMap(long ownerId) {
        Map<String, Long> result = new HashMap<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.query(
                PetDbHelper.TABLE_BADGES,
                new String[]{"badge_key", "unlocked_at"},
                "owner_id = ?",
                new String[]{String.valueOf(ownerId)},
                null,
                null,
                null
        )) {
            while (c.moveToNext()) {
                result.put(c.getString(0), c.getLong(1));
            }
        }
        return result;
    }

    /**
     * 根据当前账号累计记录总数，解锁所有已达标但尚未入库的徽章，并返回本次新解锁列表。
     */
    public List<GrowthBadge> checkAndUnlock(long ownerId, int totalRecordCount) {
        List<GrowthBadge> newlyUnlocked = new ArrayList<>();
        if (ownerId <= 0 || totalRecordCount <= 0) {
            return newlyUnlocked;
        }
        Map<String, Long> existing = queryUnlockedMap(ownerId);
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        long now = System.currentTimeMillis();
        for (GrowthBadge badge : GrowthBadge.allBadges()) {
            if (totalRecordCount >= badge.targetCount && !existing.containsKey(badge.key)) {
                ContentValues cv = new ContentValues();
                cv.put("owner_id", ownerId);
                cv.put("badge_key", badge.key);
                cv.put("unlocked_at", now);
                long row = db.insertWithOnConflict(
                        PetDbHelper.TABLE_BADGES, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                if (row > 0) {
                    newlyUnlocked.add(badge);
                }
            }
        }
        return newlyUnlocked;
    }
}
