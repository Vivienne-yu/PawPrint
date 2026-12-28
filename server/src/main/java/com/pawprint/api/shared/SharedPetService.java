package com.pawprint.api.shared;

import com.pawprint.api.common.BizException;
import com.pawprint.api.user.User;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 共享养宠业务逻辑：
 * - 生成 6 位邀请码、好友输入邀请码加入；
 * - 双方权限一致，任意改动同步并记录精确「谁修改了什么」操作日志。
 */
@Service
public class SharedPetService {

    private static final String CODE_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Path UPLOAD_DIR = Paths.get("data", "uploads");

    private final SharedPetDao dao;

    public SharedPetService(SharedPetDao dao) {
        this.dao = dao;
    }

    public Map<String, Object> enableSharing(User actor, Map<String, Object> body) {
        String name = str(body.get("name"));
        if (name.isEmpty()) {
            throw BizException.badRequest("宠物名字不能为空");
        }
        String species = str(body.get("species"));
        if (species.isEmpty()) {
            species = "猫";
        }
        String breed = str(body.get("breed"));
        int gender = intVal(body.get("gender"), 0);
        String birthday = str(body.get("birthday"));
        Double weightKg = doubleVal(body.get("weightKg"));
        String avatarFile = saveBase64File(str(body.get("avatarBase64")), "avatar_");
        long now = System.currentTimeMillis();

        String shareCode = generateUniqueCode();
        long petId = dao.insertPet(shareCode, actor.getId(), name, species, breed, gender,
                birthday, weightKg, avatarFile, now);
        dao.addMember(petId, actor.getId(), "OWNER", now);

        // 同步本地已有成长记录
        Map<String, Long> recordIdMap = new LinkedHashMap<>();
        Object recordsObj = body.get("records");
        if (recordsObj instanceof List<?> rawList) {
            for (Object itemObj : rawList) {
                if (!(itemObj instanceof Map<?, ?> m)) {
                    continue;
                }
                long localId = longVal(m.get("localId"), 0L);
                int type = intVal(m.get("type"), 3);
                String title = str(m.get("title"));
                if (title.isEmpty()) {
                    continue;
                }
                String note = str(m.get("note"));
                Double val = doubleVal(m.get("value"));
                long happenAt = longVal(m.get("happenAt"), now);
                long remoteRecId = dao.insertRecord(
                        petId, actor.getId(), actor.getNickname(), type, title, note, val, happenAt, now);
                if (localId > 0) {
                    recordIdMap.put(String.valueOf(localId), remoteRecId);
                }
            }
        }

        // 同步本地已有相册照片与留言
        Map<String, Long> photoIdMap = new LinkedHashMap<>();
        Map<String, Long> commentIdMap = new LinkedHashMap<>();
        Object photosObj = body.get("photos");
        if (photosObj instanceof List<?> rawPhotos) {
            for (Object pObj : rawPhotos) {
                if (!(pObj instanceof Map<?, ?> pm)) {
                    continue;
                }
                long localPhotoId = longVal(pm.get("localId"), 0L);
                String photoFile = saveBase64File(str(pm.get("imageBase64")), "photo_");
                if (photoFile == null) {
                    continue;
                }
                String caption = str(pm.get("caption"));
                long createdAt = longVal(pm.get("createdAt"), now);
                long remotePhotoId = dao.insertPhoto(
                        petId, actor.getId(), actor.getNickname(), photoFile, caption, createdAt);
                if (localPhotoId > 0) {
                    photoIdMap.put(String.valueOf(localPhotoId), remotePhotoId);
                }
                Object commentsObj = pm.get("comments");
                if (commentsObj instanceof List<?> rawComments) {
                    for (Object cObj : rawComments) {
                        if (!(cObj instanceof Map<?, ?> cm)) {
                            continue;
                        }
                        String content = str(cm.get("content"));
                        if (content.isEmpty()) {
                            continue;
                        }
                        String cAuthor = str(cm.get("authorName"));
                        if (cAuthor.isEmpty()) {
                            cAuthor = actor.getNickname();
                        }
                        long cTime = longVal(cm.get("createdAt"), now);
                        long remoteCommentId = dao.insertComment(
                                remotePhotoId, petId, actor.getId(), cAuthor, content, cTime);
                        long localCommentId = longVal(cm.get("localId"), 0L);
                        if (localCommentId > 0) {
                            commentIdMap.put(String.valueOf(localCommentId), remoteCommentId);
                        }
                    }
                }
            }
        }

        dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                "SHARE_CREATE", "开启了「" + name + "」的共享养宠，邀请码：" + shareCode, now);

        Map<String, Object> result = buildSnapshot(petId);
        result.put("recordIdMap", recordIdMap);
        result.put("photoIdMap", photoIdMap);
        result.put("commentIdMap", commentIdMap);
        return result;
    }

    public Map<String, Object> joinByCode(User actor, String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(Locale.ROOT);
        if (code.length() != 6) {
            throw BizException.badRequest("请输入正确的 6 位邀请码");
        }
        Map<String, Object> pet = dao.findPetByShareCode(code);
        if (pet == null) {
            throw BizException.notFound("没有找到对应的共享宠物，请核对 6 位邀请码");
        }
        long petId = ((Number) pet.get("id")).longValue();
        long now = System.currentTimeMillis();
        boolean alreadyMember = dao.isMember(petId, actor.getId());
        if (!alreadyMember) {
            dao.addMember(petId, actor.getId(), "MEMBER", now);
            dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                    "MEMBER_JOIN", "通过邀请码加入了「" + pet.get("name") + "」的共同养宠", now);
        }
        Map<String, Object> snapshot = buildSnapshot(petId);
        snapshot.put("alreadyMember", alreadyMember);
        return snapshot;
    }

    public Map<String, Object> listMySharedPets(User actor) {
        List<Map<String, Object>> pets = dao.findPetsByUser(actor.getId());
        List<Map<String, Object>> enriched = new ArrayList<>();
        for (Map<String, Object> p : pets) {
            long petId = ((Number) p.get("id")).longValue();
            Map<String, Object> item = new LinkedHashMap<>(p);
            List<Map<String, Object>> acts = dao.listActivities(petId, 1);
            if (!acts.isEmpty()) {
                item.put("latestActivity", acts.get(0));
            }
            enriched.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pets", enriched);
        return out;
    }

    public Map<String, Object> getPetSnapshot(User actor, long petId) {
        requireMembership(petId, actor);
        return buildSnapshot(petId);
    }

    public Map<String, Object> updatePet(User actor, long petId, Map<String, Object> body) {
        requireMembership(petId, actor);
        Map<String, Object> old = dao.findPetById(petId);
        if (old == null) {
            throw BizException.notFound("共享宠物不存在");
        }
        if (((Number) old.get("creatorId")).longValue() != actor.getId()) {
            throw new BizException(403, "只有开启共享的人能修改宠物档案");
        }
        String newName = str(body.get("name"));
        if (newName.isEmpty()) {
            throw BizException.badRequest("宠物名字不能为空");
        }
        String newSpecies = str(body.get("species"));
        if (newSpecies.isEmpty()) {
            newSpecies = str(old.get("species"));
        }
        String newBreed = str(body.get("breed"));
        int newGender = intVal(body.get("gender"), ((Number) old.get("gender")).intValue());
        String newBirthday = str(body.get("birthday"));
        Double newWeight = doubleVal(body.get("weightKg"));

        String avatarFile = str(old.get("avatarFile"));
        String avatarBase64 = str(body.get("avatarBase64"));
        boolean avatarChanged = false;
        if (!avatarBase64.isEmpty()) {
            String saved = saveBase64File(avatarBase64, "avatar_");
            if (saved != null) {
                avatarFile = saved;
                avatarChanged = true;
            }
        }

        List<String> diffs = new ArrayList<>();
        diffField(diffs, "名字", str(old.get("name")), newName);
        diffField(diffs, "物种", str(old.get("species")), newSpecies);
        diffField(diffs, "品种", emptyText(str(old.get("breed"))), emptyText(newBreed));
        int oldGender = ((Number) old.get("gender")).intValue();
        if (oldGender != newGender) {
            diffs.add("性别 " + genderText(oldGender) + " → " + genderText(newGender));
        }
        diffField(diffs, "生日", emptyText(str(old.get("birthday"))), emptyText(newBirthday));
        Double oldWeight = old.get("weightKg") == null ? null : ((Number) old.get("weightKg")).doubleValue();
        if (!Objects.equals(oldWeight, newWeight)) {
            diffs.add("体重 " + weightText(oldWeight) + " → " + weightText(newWeight));
        }
        if (avatarChanged) {
            diffs.add("更换了头像");
        }

        long now = System.currentTimeMillis();
        dao.updatePet(petId, newName, newSpecies, newBreed, newGender, newBirthday, newWeight,
                avatarFile.isEmpty() ? null : avatarFile, now);

        String summary = diffs.isEmpty()
                ? "更新了宠物档案"
                : "修改了宠物档案：" + String.join("、", diffs);
        dao.insertActivity(petId, actor.getId(), actor.getNickname(), "PET_UPDATE", summary, now);
        return buildSnapshot(petId);
    }

    public Map<String, Object> addRecord(User actor, long petId, Map<String, Object> body) {
        requireMembership(petId, actor);
        int type = intVal(body.get("type"), 3);
        String title = str(body.get("title"));
        if (title.isEmpty()) {
            throw BizException.badRequest("记录标题不能为空");
        }
        String note = str(body.get("note"));
        Double val = (type == 3) ? doubleVal(body.get("value")) : null;
        long now = System.currentTimeMillis();
        long happenAt = longVal(body.get("happenAt"), now);

        long recId = dao.insertRecord(
                petId, actor.getId(), actor.getNickname(), type, title, note, val, happenAt, now);
        if (type == 3 && val != null) {
            Double latest = dao.findLatestWeight(petId);
            if (latest != null) {
                dao.updatePetWeight(petId, latest, now);
            }
        }

        String desc = "新增了" + recordTypeText(type) + "记录「" + title + "」";
        if (val != null) {
            desc += "（" + String.format(Locale.CHINA, "%.1f kg", val) + "）";
        }
        dao.insertActivity(petId, actor.getId(), actor.getNickname(), "RECORD_ADD", desc, now);

        Map<String, Object> out = buildSnapshot(petId);
        out.put("recordId", recId);
        return out;
    }

    public Map<String, Object> updateRecord(User actor, long petId, long recordId, Map<String, Object> body) {
        requireMembership(petId, actor);
        Map<String, Object> old = dao.findRecordById(recordId);
        if (old == null || ((Number) old.get("petId")).longValue() != petId) {
            throw BizException.notFound("成长记录不存在");
        }
        requireAuthor(old, actor, "只能修改自己添加的记录");
        int newType = intVal(body.get("type"), ((Number) old.get("type")).intValue());
        String newTitle = str(body.get("title"));
        if (newTitle.isEmpty()) {
            throw BizException.badRequest("记录标题不能为空");
        }
        String newNote = str(body.get("note"));
        Double newVal = (newType == 3) ? doubleVal(body.get("value")) : null;
        long now = System.currentTimeMillis();
        long newHappenAt = longVal(body.get("happenAt"), ((Number) old.get("happenAt")).longValue());

        int oldType = ((Number) old.get("type")).intValue();
        String oldTitle = str(old.get("title"));
        Double oldVal = old.get("value") == null ? null : ((Number) old.get("value")).doubleValue();
        String oldNote = str(old.get("note"));

        dao.updateRecord(recordId, newType, newTitle, newNote, newVal, newHappenAt, now);
        if (oldType == 3 || newType == 3) {
            Double latest = dao.findLatestWeight(petId);
            if (latest != null) {
                dao.updatePetWeight(petId, latest, now);
            }
        }

        List<String> diffs = new ArrayList<>();
        if (oldType != newType) {
            diffs.add("类型 " + recordTypeText(oldType) + " → " + recordTypeText(newType));
        }
        if (!oldTitle.equals(newTitle)) {
            diffs.add("标题「" + oldTitle + "」→「" + newTitle + "」");
        }
        if (!Objects.equals(oldVal, newVal)) {
            diffs.add("体重 " + weightText(oldVal) + " → " + weightText(newVal));
        }
        if (!oldNote.equals(newNote)) {
            diffs.add("更新了备注");
        }
        String summary = diffs.isEmpty()
                ? "修改了记录「" + newTitle + "」"
                : "修改了记录「" + newTitle + "」：" + String.join("、", diffs);
        dao.insertActivity(petId, actor.getId(), actor.getNickname(), "RECORD_UPDATE", summary, now);
        return buildSnapshot(petId);
    }

    public Map<String, Object> deleteRecord(User actor, long petId, long recordId) {
        requireMembership(petId, actor);
        Map<String, Object> old = dao.findRecordById(recordId);
        if (old == null || ((Number) old.get("petId")).longValue() != petId) {
            throw BizException.notFound("成长记录不存在");
        }
        requireAuthor(old, actor, "只能删除自己添加的记录");
        long now = System.currentTimeMillis();
        dao.deleteRecord(recordId);
        if (((Number) old.get("type")).intValue() == 3) {
            Double latest = dao.findLatestWeight(petId);
            if (latest != null) {
                dao.updatePetWeight(petId, latest, now);
            }
        }
        dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                "RECORD_DELETE", "删除了成长记录「" + old.get("title") + "」", now);
        return buildSnapshot(petId);
    }

    public Map<String, Object> addPhoto(User actor, long petId, Map<String, Object> body) {
        requireMembership(petId, actor);
        String fileName = saveBase64File(str(body.get("imageBase64")), "photo_");
        if (fileName == null) {
            throw BizException.badRequest("照片数据不能为空");
        }
        String caption = str(body.get("caption"));
        long now = System.currentTimeMillis();
        long photoId = dao.insertPhoto(petId, actor.getId(), actor.getNickname(), fileName, caption, now);
        String summary = caption.isEmpty()
                ? "上传了 1 张宠物相册照片"
                : "上传了宠物相册照片「" + caption + "」";
        dao.insertActivity(petId, actor.getId(), actor.getNickname(), "PHOTO_ADD", summary, now);
        Map<String, Object> out = buildSnapshot(petId);
        out.put("photoId", photoId);
        out.put("fileName", fileName);
        return out;
    }

    public Map<String, Object> deletePhoto(User actor, long petId, long photoId) {
        requireMembership(petId, actor);
        Map<String, Object> old = dao.findPhotoById(photoId);
        if (old == null || ((Number) old.get("petId")).longValue() != petId) {
            throw BizException.notFound("照片不存在");
        }
        requireAuthor(old, actor, "只能删除自己上传的照片");
        long now = System.currentTimeMillis();
        dao.deletePhoto(photoId);
        deleteUploadedFileQuietly(str(old.get("fileName")));
        dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                "PHOTO_DELETE", "删除了一张宠物相册照片", now);
        return buildSnapshot(petId);
    }

    public Map<String, Object> addComment(User actor, long petId, long photoId, Map<String, Object> body) {
        requireMembership(petId, actor);
        Map<String, Object> photo = dao.findPhotoById(photoId);
        if (photo == null || ((Number) photo.get("petId")).longValue() != petId) {
            throw BizException.notFound("照片不存在");
        }
        String content = str(body.get("content"));
        if (content.isEmpty()) {
            throw BizException.badRequest("留言内容不能为空");
        }
        long now = System.currentTimeMillis();
        long commentId = dao.insertComment(photoId, petId, actor.getId(), actor.getNickname(), content, now);
        String preview = content.length() > 24 ? content.substring(0, 24) + "…" : content;
        dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                "COMMENT_ADD", "在相册照片下留言：「" + preview + "」", now);
        Map<String, Object> out = buildSnapshot(petId);
        out.put("commentId", commentId);
        return out;
    }

    public Map<String, Object> deleteComment(User actor, long petId, long photoId, long commentId) {
        requireMembership(petId, actor);
        Map<String, Object> old = dao.findCommentById(commentId);
        if (old == null || ((Number) old.get("petId")).longValue() != petId
                || ((Number) old.get("photoId")).longValue() != photoId) {
            throw BizException.notFound("留言不存在");
        }
        requireAuthor(old, actor, "只能删除自己的留言");
        long now = System.currentTimeMillis();
        dao.deleteComment(commentId);
        dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                "COMMENT_DELETE", "删除了一条相册留言", now);
        return buildSnapshot(petId);
    }

    /**
     * 退出共享：普通成员退出后不再能看到这只宠物，其他成员不受影响；
     * 创建者退出等于关闭共享，服务端共享数据全部清理，所有成员都看不到。
     */
    public Map<String, Object> leaveSharing(User actor, long petId) {
        requireMembership(petId, actor);
        Map<String, Object> pet = dao.findPetById(petId);
        if (pet == null) {
            throw BizException.notFound("共享宠物不存在");
        }
        boolean isCreator = ((Number) pet.get("creatorId")).longValue() == actor.getId();
        long now = System.currentTimeMillis();
        Map<String, Object> out = new LinkedHashMap<>();
        if (isCreator) {
            for (Map<String, Object> photo : dao.listPhotos(petId)) {
                deleteUploadedFileQuietly(str(photo.get("fileName")));
            }
            deleteUploadedFileQuietly(str(pet.get("avatarFile")));
            dao.deleteSharedPetCascade(petId);
            out.put("closed", true);
            out.put("message", "已关闭共享，所有成员都将看不到这只宠物");
        } else {
            dao.removeMember(petId, actor.getId());
            dao.insertActivity(petId, actor.getId(), actor.getNickname(),
                    "MEMBER_LEAVE", "退出了「" + pet.get("name") + "」的共同养宠", now);
            out.put("closed", false);
            out.put("message", "已退出共享");
        }
        out.put("left", true);
        return out;
    }

    public byte[] loadUploadedFile(User actor, String fileName) {
        if (fileName == null || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw BizException.badRequest("非法文件名");
        }
        if (!dao.fileBelongsToUser(fileName, actor.getId())) {
            throw new BizException(403, "你不是这张照片所属宠物的共享成员");
        }
        Path target = UPLOAD_DIR.resolve(fileName);
        if (!Files.exists(target)) {
            throw BizException.notFound("图片文件不存在");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new BizException(500, "读取图片失败");
        }
    }

    private void requireAuthor(Map<String, Object> row, User actor, String message) {
        Object authorId = row.get("authorId");
        if (!(authorId instanceof Number) || ((Number) authorId).longValue() != actor.getId()) {
            throw new BizException(403, message);
        }
    }

    private void deleteUploadedFileQuietly(String fileName) {
        if (fileName == null || fileName.isEmpty()
                || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            return;
        }
        try {
            Files.deleteIfExists(UPLOAD_DIR.resolve(fileName));
        } catch (Exception ignored) {
        }
    }

    private void requireMembership(long petId, User actor) {
        if (!dao.isMember(petId, actor.getId())) {
            throw BizException.unauthorized("你不是这只宠物的共享成员");
        }
    }

    private Map<String, Object> buildSnapshot(long petId) {
        Map<String, Object> pet = dao.findPetById(petId);
        List<Map<String, Object>> members = dao.listMembers(petId);
        List<Map<String, Object>> records = dao.listRecords(petId);
        List<Map<String, Object>> photos = dao.listPhotos(petId);
        for (Map<String, Object> p : photos) {
            long pid = ((Number) p.get("id")).longValue();
            p.put("comments", dao.listCommentsByPhoto(pid));
        }
        List<Map<String, Object>> activities = dao.listActivities(petId, 50);

        if (pet != null) {
            pet.put("memberCount", members.size());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pet", pet);
        data.put("members", members);
        data.put("records", records);
        data.put("photos", photos);
        data.put("activities", activities);
        return data;
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            if (!dao.existsShareCode(code)) {
                return code;
            }
        }
        throw new BizException(500, "生成邀请码失败，请重试");
    }

    private String saveBase64File(String base64, String prefix) {
        if (base64 == null || base64.isEmpty()) {
            return null;
        }
        try {
            Files.createDirectories(UPLOAD_DIR);
            byte[] bytes = Base64.getDecoder().decode(base64);
            if (bytes.length == 0) {
                return null;
            }
            String fileName = prefix + System.currentTimeMillis() + "_"
                    + java.util.UUID.randomUUID().toString().replace("-", "") + ".jpg";
            Files.write(UPLOAD_DIR.resolve(fileName), bytes);
            return fileName;
        } catch (Exception e) {
            return null;
        }
    }

    private static void diffField(List<String> diffs, String label, String oldVal, String newVal) {
        if (!Objects.equals(oldVal, newVal)) {
            diffs.add(label + " " + oldVal + " → " + newVal);
        }
    }

    private static String emptyText(String s) {
        return (s == null || s.isEmpty()) ? "未填" : s;
    }

    private static String genderText(int g) {
        if (g == 1) return "公";
        if (g == 2) return "母";
        return "未知";
    }

    private static String weightText(Double w) {
        return w == null ? "未填" : String.format(Locale.CHINA, "%.1fkg", w);
    }

    private static String recordTypeText(int type) {
        if (type == 1) return "疫苗";
        if (type == 2) return "驱虫";
        if (type == 3) return "体重";
        if (type == 4) return "就诊";
        return "备注";
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o, int fallback) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o == null ? fallback : Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static long longVal(Object o, long fallback) {
        if (o instanceof Number n) return n.longValue();
        try {
            return o == null ? fallback : Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static Double doubleVal(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.doubleValue();
        try {
            String s = String.valueOf(o).trim();
            return s.isEmpty() ? null : Double.parseDouble(s);
        } catch (Exception e) {
            return null;
        }
    }
}
