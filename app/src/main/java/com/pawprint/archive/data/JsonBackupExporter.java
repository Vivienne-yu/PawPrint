package com.pawprint.archive.data;

import android.content.Context;

import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.data.model.Reminder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 本地数据打包生成 JSON 文件（对应教材 6.6.3 生成 JSON + 6.2 文件存储）。
 *
 * 输出路径：应用私有内部目录 files/backup/export.json。
 */
public final class JsonBackupExporter {

    private static final String DIR_BACKUP = "backup";
    private static final String FILE_EXPORT_JSON = "export.json";

    private JsonBackupExporter() {
    }

    public static File getExportFile(Context context) {
        File dir = new File(context.getFilesDir(), DIR_BACKUP);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, FILE_EXPORT_JSON);
    }

    public static File export(Context context,
                              long ownerId,
                              String username,
                              List<Pet> pets,
                              List<PetRecord> records,
                              List<Reminder> reminders) throws JSONException, IOException {
        JSONObject root = new JSONObject();
        root.put("app", "PawPrint");
        root.put("schemaVersion", 2);
        root.put("exportedAt", System.currentTimeMillis());
        root.put("ownerId", ownerId);
        root.put("username", username == null ? "" : username);

        JSONArray petsArr = new JSONArray();
        if (pets != null) {
            for (Pet pet : pets) {
                JSONObject obj = new JSONObject();
                obj.put("id", pet.id);
                obj.put("name", pet.name);
                obj.put("species", pet.species);
                obj.put("breed", pet.breed == null ? "" : pet.breed);
                obj.put("gender", pet.gender);
                obj.put("birthday", pet.birthday == null ? "" : pet.birthday);
                if (pet.weightKg != null) {
                    obj.put("weightKg", pet.weightKg);
                } else {
                    obj.put("weightKg", JSONObject.NULL);
                }
                obj.put("avatarPath", pet.avatarPath == null ? "" : pet.avatarPath);
                obj.put("createdAt", pet.createdAt);
                obj.put("updatedAt", pet.updatedAt);
                petsArr.put(obj);
            }
        }
        root.put("pets", petsArr);

        JSONArray recordsArr = new JSONArray();
        if (records != null) {
            for (PetRecord r : records) {
                JSONObject obj = new JSONObject();
                obj.put("id", r.id);
                obj.put("petId", r.petId);
                obj.put("petName", r.petName == null ? "" : r.petName);
                obj.put("type", r.type);
                obj.put("title", r.title);
                obj.put("note", r.note == null ? "" : r.note);
                if (r.value != null) {
                    obj.put("value", r.value);
                } else {
                    obj.put("value", JSONObject.NULL);
                }
                obj.put("happenAt", r.happenAt);
                obj.put("createdAt", r.createdAt);
                recordsArr.put(obj);
            }
        }
        root.put("records", recordsArr);

        JSONArray remindersArr = new JSONArray();
        if (reminders != null) {
            for (Reminder rem : reminders) {
                JSONObject obj = new JSONObject();
                obj.put("id", rem.id);
                obj.put("petId", rem.petId);
                obj.put("petName", rem.petName == null ? "" : rem.petName);
                obj.put("type", rem.type);
                obj.put("title", rem.title);
                obj.put("nextAt", rem.nextAt);
                obj.put("repeatDays", rem.repeatDays);
                obj.put("enabled", rem.enabled);
                obj.put("notified", rem.notified);
                remindersArr.put(obj);
            }
        }
        root.put("reminders", remindersArr);

        File outFile = getExportFile(context);
        byte[] bytes = root.toString(2).getBytes(StandardCharsets.UTF_8);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(bytes);
            fos.flush();
        }
        return outFile;
    }
}
