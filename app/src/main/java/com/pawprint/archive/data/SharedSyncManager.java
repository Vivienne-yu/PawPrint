package com.pawprint.archive.data;

import android.content.Context;
import android.text.TextUtils;
import android.util.Base64;

import com.pawprint.archive.data.db.PetDao;
import com.pawprint.archive.data.db.PhotoCommentDao;
import com.pawprint.archive.data.db.PhotoDao;
import com.pawprint.archive.data.db.RecordDao;
import com.pawprint.archive.data.db.ReminderDao;
import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetPhoto;
import com.pawprint.archive.data.model.PetRecord;
import com.pawprint.archive.data.model.PhotoComment;
import com.pawprint.archive.data.model.SharedActivityLog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 共享养宠双向同步管理器（所有方法均在 DbExecutor 后台线程调用）：
 * - 本地 SQLite 作为即时缓存，本机 8090 Spring Boot + H2 作为共享真源；
 * - 任一方修改档案、成长记录、相册照片、照片留言都会推送到服务端，并拉回精确的「谁修改了什么」动态日志。
 */
public final class SharedSyncManager {

    private SharedSyncManager() {
    }

    public static final class SyncResult {
        public final boolean ok;
        public final String message;
        public final long localPetId;
        public final String shareCode;
        public final List<String> memberNames;
        public final List<SharedActivityLog> activities;
        /** 服务端明确拒绝（无权限/不是成员）：界面不能再回退成本地保存或本地删除。 */
        public final boolean denied;

        public SyncResult(boolean ok, String message, long localPetId, String shareCode,
                          List<String> memberNames, List<SharedActivityLog> activities) {
            this(ok, message, localPetId, shareCode, memberNames, activities, false);
        }

        public SyncResult(boolean ok, String message, long localPetId, String shareCode,
                          List<String> memberNames, List<SharedActivityLog> activities,
                          boolean denied) {
            this.ok = ok;
            this.message = message;
            this.localPetId = localPetId;
            this.shareCode = shareCode;
            this.memberNames = memberNames != null ? memberNames : new ArrayList<>();
            this.activities = activities != null ? activities : new ArrayList<>();
            this.denied = denied;
        }

        static SyncResult failure(ApiClient.Result res, long localPetId, String shareCode) {
            boolean denied = res.code == 401 || res.code == 403;
            String msg = res.message == null || res.message.isEmpty() ? "同步失败" : res.message;
            return new SyncResult(false, msg, localPetId, shareCode, null, null, denied);
        }
    }

    /** 将本地宠物一键升级为共享宠物，上传已有档案/记录/相册留言，并生成 6 位邀请码。 */
    public static SyncResult enableSharing(Context context, long localPetId) {
        SessionManager session = new SessionManager(context);
        if (!session.isLoggedIn()) {
            return new SyncResult(false, "请先登录账号再开启共享养宠", localPetId, null, null, null);
        }
        PetDao petDao = new PetDao(context);
        RecordDao recordDao = new RecordDao(context);
        PhotoDao photoDao = new PhotoDao(context);
        PhotoCommentDao commentDao = new PhotoCommentDao(context);

        Pet pet = petDao.queryById(localPetId);
        if (pet == null) {
            return new SyncResult(false, "未找到宠物档案", localPetId, null, null, null);
        }
        if (pet.isShared && pet.remoteId > 0 && !TextUtils.isEmpty(pet.shareCode)) {
            return syncPetDetail(context, localPetId);
        }

        try {
            JSONObject body = new JSONObject();
            body.put("name", pet.name);
            body.put("species", pet.species);
            body.put("breed", pet.breed == null ? "" : pet.breed);
            body.put("gender", pet.gender);
            body.put("birthday", pet.birthday == null ? "" : pet.birthday);
            if (pet.weightKg != null) {
                body.put("weightKg", pet.weightKg);
            }
            String avatarB64 = encodeFileBase64(pet.avatarPath);
            if (!TextUtils.isEmpty(avatarB64)) {
                body.put("avatarBase64", avatarB64);
            }

            List<PetRecord> localRecords = recordDao.queryByPet(localPetId);
            JSONArray recArr = new JSONArray();
            for (PetRecord r : localRecords) {
                JSONObject ro = new JSONObject();
                ro.put("localId", r.id);
                ro.put("type", r.type);
                ro.put("title", r.title);
                ro.put("note", r.note == null ? "" : r.note);
                if (r.value != null) {
                    ro.put("value", r.value);
                }
                ro.put("happenAt", r.happenAt);
                recArr.put(ro);
            }
            body.put("records", recArr);

            List<PetPhoto> localPhotos = photoDao.queryByPet(localPetId);
            JSONArray photoArr = new JSONArray();
            for (PetPhoto p : localPhotos) {
                String imgB64 = encodeFileBase64(p.localPath);
                if (TextUtils.isEmpty(imgB64)) {
                    continue;
                }
                JSONObject po = new JSONObject();
                po.put("localId", p.id);
                po.put("imageBase64", imgB64);
                po.put("caption", p.caption == null ? "" : p.caption);
                po.put("createdAt", p.createdAt);
                JSONArray cArr = new JSONArray();
                for (PhotoComment c : commentDao.queryByPhoto(p.id)) {
                    JSONObject co = new JSONObject();
                    co.put("localId", c.id);
                    co.put("authorName", c.authorName);
                    co.put("content", c.content);
                    co.put("createdAt", c.createdAt);
                    cArr.put(co);
                }
                po.put("comments", cArr);
                photoArr.put(po);
            }
            body.put("photos", photoArr);

            ApiClient.Result res = ApiClient.postSync("/shared/pets/enable", body, session.token());
            if (!res.isOk() || res.data == null) {
                return new SyncResult(false, res.message, localPetId, null, null, null);
            }
            return applySnapshot(context, session.userId(), session.token(), localPetId, res.data);
        } catch (Exception e) {
            return new SyncResult(false, "开启共享失败：" + e.getMessage(), localPetId, null, null, null);
        }
    }

    /** 好友输入 6 位邀请码加入共享宠物，全量拉取档案、记录、相册与留言。 */
    public static SyncResult joinByCode(Context context, String shareCode) {
        SessionManager session = new SessionManager(context);
        if (!session.isLoggedIn()) {
            return new SyncResult(false, "请先登录账号再加入共享宠物", -1L, null, null, null);
        }
        try {
            JSONObject body = new JSONObject();
            body.put("shareCode", shareCode == null ? "" : shareCode.trim());
            ApiClient.Result res = ApiClient.postSync("/shared/pets/join", body, session.token());
            if (!res.isOk() || res.data == null) {
                return new SyncResult(false, res.message, -1L, null, null, null);
            }
            return applySnapshot(context, session.userId(), session.token(), -1L, res.data);
        } catch (Exception e) {
            return new SyncResult(false, "加入失败：" + e.getMessage(), -1L, null, null, null);
        }
    }

    /** 首页静默拉取当前用户参与的所有共享宠物列表并更新本地缓存。 */
    public static void syncMySharedPets(Context context) {
        SessionManager session = new SessionManager(context);
        if (!session.isLoggedIn()) {
            return;
        }
        ApiClient.Result res = ApiClient.getSync("/shared/pets", session.token());
        if (!res.isOk() || res.data == null) {
            return;
        }
        JSONArray petsArr = res.data.optJSONArray("pets");
        if (petsArr == null) {
            return;
        }
        PetDao petDao = new PetDao(context);
        long ownerId = session.userId();
        for (int i = 0; i < petsArr.length(); i++) {
            JSONObject pObj = petsArr.optJSONObject(i);
            if (pObj == null) {
                continue;
            }
            upsertPetHeader(context, petDao, ownerId, session.token(), -1L, pObj);
        }
    }

    /** 拉取单只共享宠物的完整最新快照（档案 + 成员 + 记录 + 相册 + 留言 + 动态日志）。 */
    public static SyncResult syncPetDetail(Context context, long localPetId) {
        SessionManager session = new SessionManager(context);
        PetDao petDao = new PetDao(context);
        Pet pet = petDao.queryById(localPetId);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || !session.isLoggedIn()) {
            return new SyncResult(false, "", localPetId, pet != null ? pet.shareCode : null, null, null);
        }
        ApiClient.Result res = ApiClient.getSync("/shared/pets/" + pet.remoteId, session.token());
        if (!res.isOk() || res.data == null) {
            return new SyncResult(false, res.message, localPetId, pet.shareCode, null, null);
        }
        return applySnapshot(context, session.userId(), session.token(), localPetId, res.data);
    }

    /** 推送宠物档案修改到云端（由服务端自动比对生成「谁修改了什么」日志）。非共享宠物返回 null。 */
    public static SyncResult pushPetUpdate(Context context, Pet pet, boolean avatarChanged) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("name", pet.name);
            body.put("species", pet.species);
            body.put("breed", pet.breed == null ? "" : pet.breed);
            body.put("gender", pet.gender);
            body.put("birthday", pet.birthday == null ? "" : pet.birthday);
            if (pet.weightKg != null) {
                body.put("weightKg", pet.weightKg);
            }
            if (avatarChanged && !TextUtils.isEmpty(pet.avatarPath)) {
                String b64 = encodeFileBase64(pet.avatarPath);
                if (!TextUtils.isEmpty(b64)) {
                    body.put("avatarBase64", b64);
                }
            }
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + pet.remoteId + "/update", body, session.token());
            if (res.isOk() && res.data != null) {
                return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
            }
            return SyncResult.failure(res, pet.id, pet.shareCode);
        } catch (Exception e) {
            return new SyncResult(false, "同步失败：" + e.getMessage(), pet.id, pet.shareCode, null, null);
        }
    }

    /** 推送新增成长记录到云端并同步回本地。 */
    public static SyncResult pushRecordAdd(Context context, Pet pet, PetRecord record) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        try {
            JSONObject body = recordToJson(record);
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + pet.remoteId + "/records", body, session.token());
            if (res.isOk() && res.data != null) {
                return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
            }
            return SyncResult.failure(res, pet.id, pet.shareCode);
        } catch (Exception e) {
            return new SyncResult(false, "同步失败：" + e.getMessage(), pet.id, pet.shareCode, null, null);
        }
    }

    /** 推送修改成长记录到云端并同步回本地。 */
    public static SyncResult pushRecordUpdate(Context context, Pet pet, PetRecord record) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || record.remoteId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        try {
            JSONObject body = recordToJson(record);
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + pet.remoteId + "/records/" + record.remoteId + "/update",
                    body, session.token());
            if (res.isOk() && res.data != null) {
                return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
            }
            return SyncResult.failure(res, pet.id, pet.shareCode);
        } catch (Exception e) {
            return new SyncResult(false, "同步失败：" + e.getMessage(), pet.id, pet.shareCode, null, null);
        }
    }

    /** 推送删除成长记录到云端并同步回本地。 */
    public static SyncResult pushRecordDelete(Context context, Pet pet, PetRecord record) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || record.remoteId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        ApiClient.Result res = ApiClient.postSync(
                "/shared/pets/" + pet.remoteId + "/records/" + record.remoteId + "/delete",
                new JSONObject(), session.token());
        if (res.isOk() && res.data != null) {
            return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
        }
        return SyncResult.failure(res, pet.id, pet.shareCode);
    }

    /** 推送上传相册照片到云端并同步回本地。 */
    public static SyncResult pushPhotoAdd(Context context, Pet pet, String localPath, String caption) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        try {
            String b64 = encodeFileBase64(localPath);
            if (TextUtils.isEmpty(b64)) {
                return null;
            }
            JSONObject body = new JSONObject();
            body.put("imageBase64", b64);
            body.put("caption", caption == null ? "" : caption);
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + pet.remoteId + "/photos", body, session.token());
            if (res.isOk() && res.data != null) {
                return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
            }
            return SyncResult.failure(res, pet.id, pet.shareCode);
        } catch (Exception e) {
            return new SyncResult(false, "同步失败：" + e.getMessage(), pet.id, pet.shareCode, null, null);
        }
    }

    /** 推送删除相册照片到云端。 */
    public static SyncResult pushPhotoDelete(Context context, Pet pet, long remotePhotoId) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || remotePhotoId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        ApiClient.Result res = ApiClient.postSync(
                "/shared/pets/" + pet.remoteId + "/photos/" + remotePhotoId + "/delete",
                new JSONObject(), session.token());
        if (res.isOk() && res.data != null) {
            return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
        }
        return SyncResult.failure(res, pet.id, pet.shareCode);
    }

    /** 推送发表照片留言到云端。 */
    public static SyncResult pushCommentAdd(Context context, Pet pet, long remotePhotoId, String content) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || remotePhotoId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        try {
            JSONObject body = new JSONObject();
            body.put("content", content);
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + pet.remoteId + "/photos/" + remotePhotoId + "/comments",
                    body, session.token());
            if (res.isOk() && res.data != null) {
                return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
            }
            return SyncResult.failure(res, pet.id, pet.shareCode);
        } catch (Exception e) {
            return new SyncResult(false, "同步失败：" + e.getMessage(), pet.id, pet.shareCode, null, null);
        }
    }

    /** 推送删除照片留言到云端。 */
    public static SyncResult pushCommentDelete(Context context, Pet pet, long remotePhotoId, long remoteCommentId) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0 || remotePhotoId <= 0 || remoteCommentId <= 0 || !session.isLoggedIn()) {
            return null;
        }
        ApiClient.Result res = ApiClient.postSync(
                "/shared/pets/" + pet.remoteId + "/photos/" + remotePhotoId + "/comments/" + remoteCommentId + "/delete",
                new JSONObject(), session.token());
        if (res.isOk() && res.data != null) {
            return applySnapshot(context, session.userId(), session.token(), pet.id, res.data);
        }
        return SyncResult.failure(res, pet.id, pet.shareCode);
    }

    /**
     * 退出/关闭共享（服务端）：普通成员退出不影响他人，创建者退出等于关闭共享。
     * 成功后调用方再删本地数据；失败时本地数据保留，避免删了又被同步建回来。
     */
    public static SyncResult leaveSharing(Context context, Pet pet) {
        SessionManager session = new SessionManager(context);
        if (pet == null || !pet.isShared || pet.remoteId <= 0) {
            return new SyncResult(true, "", pet != null ? pet.id : -1L, null, null, null);
        }
        if (!session.isLoggedIn()) {
            return new SyncResult(false, "请先登录再退出共享", pet.id, pet.shareCode, null, null, true);
        }
        ApiClient.Result res = ApiClient.postSync(
                "/shared/pets/" + pet.remoteId + "/leave", new JSONObject(), session.token());
        if (res.isOk()) {
            String msg = res.data != null ? res.data.optString("message", "已退出共享") : "已退出共享";
            return new SyncResult(true, msg, pet.id, pet.shareCode, null, null);
        }
        // 创建者已关闭共享时服务端已无此成员关系，按已退出处理，本地数据照常可删
        if (res.message != null && res.message.contains("不是这只宠物的共享成员")) {
            return new SyncResult(true, "共享已关闭", pet.id, pet.shareCode, null, null);
        }
        return SyncResult.failure(res, pet.id, pet.shareCode);
    }

    /** 删除本地宠物全部数据：提醒、记录、相册照片与留言、照片文件、头像、档案行。 */
    public static void deleteLocalPet(Context context, long localPetId) {
        PetDao petDao = new PetDao(context);
        Pet pet = petDao.queryById(localPetId);
        PhotoDao photoDao = new PhotoDao(context);
        for (PetPhoto photo : photoDao.queryByPet(localPetId)) {
            PhotoStore.deleteFileQuietly(photo.localPath);
        }
        photoDao.deleteByPetId(localPetId);
        new RecordDao(context).deleteByPetId(localPetId);
        new ReminderDao(context).deleteByPetId(localPetId);
        petDao.deleteById(localPetId);
        if (pet != null) {
            PhotoStore.deleteFileQuietly(pet.avatarPath);
        }
    }

    private static SyncResult applySnapshot(Context context,
                                            long ownerId,
                                            String token,
                                            long preferredLocalPetId,
                                            JSONObject data) {
        SyncResult first = applySnapshotInternal(context, ownerId, token, preferredLocalPetId, data);
        if (!first.ok) {
            return first;
        }
        return pushPendingAndRefresh(context, ownerId, token, first);
    }

    /**
     * 补推断网期间本地新增的记录/照片/留言（remoteId<=0）。
     * 补推成功回填 remoteId 并拉一次最新快照；补推失败就保留本地数据，下次同步再试，绝不删除。
     */
    private static SyncResult pushPendingAndRefresh(Context context, long ownerId,
                                                    String token, SyncResult first) {
        PetDao petDao = new PetDao(context);
        Pet pet = petDao.queryById(first.localPetId);
        if (pet == null || !pet.isShared || pet.remoteId <= 0) {
            return first;
        }
        RecordDao recordDao = new RecordDao(context);
        PhotoDao photoDao = new PhotoDao(context);
        PhotoCommentDao commentDao = new PhotoCommentDao(context);

        List<PetRecord> pendingRecords = new ArrayList<>();
        for (PetRecord r : recordDao.queryByPet(pet.id)) {
            if (r.remoteId <= 0) {
                pendingRecords.add(r);
            }
        }
        List<PetPhoto> allPhotos = photoDao.queryByPet(pet.id);
        List<PetPhoto> pendingPhotos = new ArrayList<>();
        for (PetPhoto p : allPhotos) {
            if (p.remoteId <= 0) {
                pendingPhotos.add(p);
            }
        }
        boolean hasPendingComments = false;
        for (PetPhoto p : allPhotos) {
            for (PhotoComment c : commentDao.queryByPhoto(p.id)) {
                if (c.remoteId <= 0) {
                    hasPendingComments = true;
                    break;
                }
            }
        }
        if (pendingRecords.isEmpty() && pendingPhotos.isEmpty() && !hasPendingComments) {
            return first;
        }

        boolean anySuccess = false;
        for (PetRecord r : pendingRecords) {
            try {
                ApiClient.Result res = ApiClient.postSync(
                        "/shared/pets/" + pet.remoteId + "/records", recordToJson(r), token);
                if (res.isOk() && res.data != null) {
                    long remoteId = res.data.optLong("recordId", 0L);
                    if (remoteId > 0) {
                        recordDao.updateRemoteId(r.id, remoteId);
                    }
                    anySuccess = true;
                }
            } catch (Exception ignored) {
            }
        }
        for (PetPhoto p : pendingPhotos) {
            try {
                String b64 = encodeFileBase64(p.localPath);
                if (TextUtils.isEmpty(b64)) {
                    continue;
                }
                JSONObject body = new JSONObject();
                body.put("imageBase64", b64);
                body.put("caption", p.caption == null ? "" : p.caption);
                ApiClient.Result res = ApiClient.postSync(
                        "/shared/pets/" + pet.remoteId + "/photos", body, token);
                if (res.isOk() && res.data != null) {
                    long remotePhotoId = res.data.optLong("photoId", 0L);
                    if (remotePhotoId > 0) {
                        photoDao.updateRemoteInfo(p.id, remotePhotoId,
                                res.data.optString("fileName", p.remoteUrl));
                        p.remoteId = remotePhotoId;
                        anySuccess = true;
                        // 这张照片下断网时留的留言，跟着一起补推
                        for (PhotoComment c : commentDao.queryByPhoto(p.id)) {
                            if (c.remoteId <= 0
                                    && pushPendingComment(token, pet.remoteId, remotePhotoId, c, commentDao)) {
                                anySuccess = true;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        for (PetPhoto p : allPhotos) {
            if (p.remoteId <= 0) {
                continue;
            }
            for (PhotoComment c : commentDao.queryByPhoto(p.id)) {
                if (c.remoteId <= 0
                        && pushPendingComment(token, pet.remoteId, p.remoteId, c, commentDao)) {
                    anySuccess = true;
                }
            }
        }

        if (!anySuccess) {
            return first;
        }
        ApiClient.Result res = ApiClient.getSync("/shared/pets/" + pet.remoteId, token);
        if (res.isOk() && res.data != null) {
            return applySnapshotInternal(context, ownerId, token, pet.id, res.data);
        }
        return first;
    }

    private static boolean pushPendingComment(String token, long remotePetId, long remotePhotoId,
                                              PhotoComment comment, PhotoCommentDao commentDao) {
        try {
            JSONObject body = new JSONObject();
            body.put("content", comment.content);
            ApiClient.Result res = ApiClient.postSync(
                    "/shared/pets/" + remotePetId + "/photos/" + remotePhotoId + "/comments",
                    body, token);
            if (res.isOk() && res.data != null) {
                long remoteId = res.data.optLong("commentId", 0L);
                if (remoteId > 0) {
                    commentDao.updateRemoteId(comment.id, remoteId);
                }
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static SyncResult applySnapshotInternal(Context context,
                                                    long ownerId,
                                                    String token,
                                                    long preferredLocalPetId,
                                                    JSONObject data) {
        JSONObject petObj = data.optJSONObject("pet");
        if (petObj == null) {
            return new SyncResult(false, "同步数据缺少宠物信息", preferredLocalPetId, null, null, null);
        }

        PetDao petDao = new PetDao(context);
        RecordDao recordDao = new RecordDao(context);
        PhotoDao photoDao = new PhotoDao(context);
        PhotoCommentDao commentDao = new PhotoCommentDao(context);

        Pet localPet = upsertPetHeader(context, petDao, ownerId, token, preferredLocalPetId, petObj);

        // 开启共享时服务端回传本地 id -> 远端 id 映射，先回填，避免本地原件被当成未同步数据重复补推
        applyIdMap(data.optJSONObject("recordIdMap"),
                (localId, remoteId) -> recordDao.updateRemoteId(localId, remoteId));
        applyIdMap(data.optJSONObject("photoIdMap"),
                (localId, remoteId) -> photoDao.updateRemoteInfo(localId, remoteId, null));
        applyIdMap(data.optJSONObject("commentIdMap"),
                (localId, remoteId) -> commentDao.updateRemoteId(localId, remoteId));

        // 同步成员名称
        List<String> memberNames = new ArrayList<>();
        JSONArray memArr = data.optJSONArray("members");
        if (memArr != null) {
            for (int i = 0; i < memArr.length(); i++) {
                JSONObject m = memArr.optJSONObject(i);
                if (m != null) {
                    String nick = m.optString("nickname", m.optString("username", "成员"));
                    memberNames.add(nick);
                }
            }
        }

        // 同步成长记录
        JSONArray recArr = data.optJSONArray("records");
        if (recArr != null) {
            List<PetRecord> list = new ArrayList<>();
            for (int i = 0; i < recArr.length(); i++) {
                JSONObject ro = recArr.optJSONObject(i);
                if (ro == null) {
                    continue;
                }
                PetRecord r = new PetRecord();
                r.petId = localPet.id;
                r.remoteId = ro.optLong("id", 0L);
                r.authorName = ro.optString("authorName", "");
                r.type = ro.optInt("type", PetRecord.TYPE_WEIGHT);
                r.title = ro.optString("title", "");
                r.note = ro.optString("note", "");
                r.value = ro.isNull("value") ? null : ro.optDouble("value");
                r.happenAt = ro.optLong("happenAt", System.currentTimeMillis());
                r.createdAt = ro.optLong("createdAt", System.currentTimeMillis());
                list.add(r);
            }
            recordDao.replaceByPet(localPet.id, list);
        }

        // 同步相册照片与留言（按 remoteId 增量保留已下载本地缓存，清理已删照片）
        JSONArray photoArr = data.optJSONArray("photos");
        if (photoArr != null) {
            List<PetPhoto> existingLocal = photoDao.queryByPet(localPet.id);
            Map<Long, PetPhoto> byRemote = new HashMap<>();
            for (PetPhoto ep : existingLocal) {
                if (ep.remoteId > 0) {
                    byRemote.put(ep.remoteId, ep);
                }
            }
            Map<Long, Boolean> aliveRemoteIds = new HashMap<>();

            for (int i = 0; i < photoArr.length(); i++) {
                JSONObject po = photoArr.optJSONObject(i);
                if (po == null) {
                    continue;
                }
                long rPhotoId = po.optLong("id", 0L);
                if (rPhotoId <= 0) {
                    continue;
                }
                aliveRemoteIds.put(rPhotoId, true);
                String fileName = po.optString("fileName", "");
                String cachedPath = ensureRemotePhotoCached(context, fileName, token);

                PetPhoto existing = byRemote.get(rPhotoId);
                long localPhotoId;
                if (existing == null) {
                    PetPhoto np = new PetPhoto();
                    np.remoteId = rPhotoId;
                    np.petId = localPet.id;
                    np.ownerId = ownerId;
                    np.authorName = po.optString("authorName", "铲屎官");
                    np.localPath = cachedPath;
                    np.remoteUrl = fileName;
                    np.caption = po.optString("caption", "");
                    np.createdAt = po.optLong("createdAt", System.currentTimeMillis());
                    localPhotoId = photoDao.insert(np);
                } else {
                    localPhotoId = existing.id;
                    if (!TextUtils.isEmpty(cachedPath)
                            && (TextUtils.isEmpty(existing.localPath) || !new File(existing.localPath).exists())) {
                        photoDao.updateLocalPath(localPhotoId, cachedPath);
                    }
                }

                JSONArray cArr = po.optJSONArray("comments");
                List<PhotoComment> commentList = new ArrayList<>();
                if (cArr != null) {
                    for (int j = 0; j < cArr.length(); j++) {
                        JSONObject co = cArr.optJSONObject(j);
                        if (co == null) {
                            continue;
                        }
                        PhotoComment c = new PhotoComment();
                        c.remoteId = co.optLong("id", 0L);
                        c.photoId = localPhotoId;
                        c.authorId = co.optLong("authorId", 0L);
                        c.authorName = co.optString("authorName", "铲屎官");
                        c.content = co.optString("content", "");
                        c.createdAt = co.optLong("createdAt", System.currentTimeMillis());
                        commentList.add(c);
                    }
                }
                commentDao.replaceByPhoto(localPhotoId, commentList);
            }

            // 只删除云端已移除的已同步照片；remoteId<=0 是断网本地新增、待补推的，绝不能删
            for (PetPhoto ep : existingLocal) {
                if (ep.remoteId > 0 && !aliveRemoteIds.containsKey(ep.remoteId)) {
                    photoDao.deleteById(ep.id);
                }
            }
        }

        // 解析动态变更日志
        List<SharedActivityLog> activities = new ArrayList<>();
        JSONArray actArr = data.optJSONArray("activities");
        if (actArr != null) {
            for (int i = 0; i < actArr.length(); i++) {
                JSONObject ao = actArr.optJSONObject(i);
                if (ao == null) {
                    continue;
                }
                SharedActivityLog log = new SharedActivityLog();
                log.id = ao.optLong("id", 0L);
                log.actorId = ao.optLong("actorId", 0L);
                log.actorName = ao.optString("actorName", "成员");
                log.actionType = ao.optString("actionType", "");
                log.summary = ao.optString("summary", "");
                log.createdAt = ao.optLong("createdAt", System.currentTimeMillis());
                activities.add(log);
            }
        }

        return new SyncResult(true, "同步成功", localPet.id, localPet.shareCode, memberNames, activities);
    }

    private interface IdMapApplier {
        void apply(long localId, long remoteId);
    }

    private static void applyIdMap(JSONObject map, IdMapApplier applier) {
        if (map == null) {
            return;
        }
        java.util.Iterator<String> keys = map.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            try {
                long localId = Long.parseLong(key);
                long remoteId = map.optLong(key, 0L);
                if (localId > 0 && remoteId > 0) {
                    applier.apply(localId, remoteId);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private static Pet upsertPetHeader(Context context,
                                       PetDao petDao,
                                       long ownerId,
                                       String token,
                                       long preferredLocalPetId,
                                       JSONObject petObj) {
        long remoteId = petObj.optLong("id", 0L);
        String shareCode = petObj.optString("shareCode", "");
        int memberCount = Math.max(1, petObj.optInt("memberCount", 1));
        String avatarFile = petObj.optString("avatarFile", "");

        Pet local = null;
        if (preferredLocalPetId > 0) {
            local = petDao.queryById(preferredLocalPetId);
        }
        if (local == null && remoteId > 0) {
            local = petDao.queryByRemoteId(ownerId, remoteId);
        }

        boolean isNew = (local == null);
        if (isNew) {
            local = new Pet();
            local.ownerId = ownerId;
        }
        local.remoteId = remoteId;
        local.shareCode = shareCode;
        local.isShared = true;
        local.memberCount = memberCount;
        local.name = petObj.optString("name", local.name == null ? "未命名" : local.name);
        local.species = petObj.optString("species", "猫");
        local.breed = petObj.optString("breed", "");
        local.gender = petObj.optInt("gender", Pet.GENDER_UNKNOWN);
        local.birthday = petObj.optString("birthday", "");
        local.weightKg = petObj.isNull("weightKg") ? null : petObj.optDouble("weightKg");

        if (!TextUtils.isEmpty(avatarFile)) {
            String cachedAvatar = ensureRemoteAvatarCached(context, avatarFile, token);
            if (!TextUtils.isEmpty(cachedAvatar)) {
                local.avatarPath = cachedAvatar;
            }
        }

        if (isNew) {
            petDao.insert(local);
        } else {
            petDao.update(local);
        }
        return local;
    }

    private static String ensureRemoteAvatarCached(Context context, String fileName, String token) {
        if (TextUtils.isEmpty(fileName)) {
            return null;
        }
        File target = new File(PhotoStore.getAvatarsDir(context), "shared_" + fileName);
        if (target.exists() && target.length() > 0) {
            return target.getAbsolutePath();
        }
        byte[] bytes = ApiClient.downloadBytesSync("/shared/files/" + fileName, token);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try (FileOutputStream fos = new FileOutputStream(target)) {
            fos.write(bytes);
            fos.flush();
            return target.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private static String ensureRemotePhotoCached(Context context, String fileName, String token) {
        if (TextUtils.isEmpty(fileName)) {
            return null;
        }
        File target = new File(PhotoStore.getAlbumsDir(context), "shared_" + fileName);
        if (target.exists() && target.length() > 0) {
            return target.getAbsolutePath();
        }
        byte[] bytes = ApiClient.downloadBytesSync("/shared/files/" + fileName, token);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return PhotoStore.saveAlbumBytes(context, bytes, "shared_" + fileName);
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject recordToJson(PetRecord record) throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("type", record.type);
        obj.put("title", record.title);
        obj.put("note", record.note == null ? "" : record.note);
        if (record.type == PetRecord.TYPE_WEIGHT && record.value != null) {
            obj.put("value", record.value);
        }
        obj.put("happenAt", record.happenAt);
        return obj;
    }

    private static String encodeFileBase64(String path) {
        if (TextUtils.isEmpty(path)) {
            return null;
        }
        File file = new File(path);
        if (!file.exists() || file.length() == 0) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = fis.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }
}
