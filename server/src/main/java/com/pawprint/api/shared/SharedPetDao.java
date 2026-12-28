package com.pawprint.api.shared;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 共享养宠数据库访问层（共享宠物、成员、记录、相册照片、照片留言、变更日志）。
 */
@Repository
public class SharedPetDao {

    private final JdbcTemplate jdbc;

    public SharedPetDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean existsShareCode(String code) {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shared_pets WHERE share_code = ?",
                Integer.class, code);
        return cnt != null && cnt > 0;
    }

    public long insertPet(String shareCode, long creatorId, String name, String species,
                          String breed, int gender, String birthday, Double weightKg,
                          String avatarFile, long now) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO shared_pets (share_code, creator_id, name, species, breed, gender, "
                            + "birthday, weight_kg, avatar_file, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, shareCode);
            ps.setLong(2, creatorId);
            ps.setString(3, name);
            ps.setString(4, species);
            ps.setString(5, breed);
            ps.setInt(6, gender);
            ps.setString(7, birthday);
            if (weightKg != null) {
                ps.setDouble(8, weightKg);
            } else {
                ps.setNull(8, Types.DOUBLE);
            }
            ps.setString(9, avatarFile);
            ps.setLong(10, now);
            ps.setLong(11, now);
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key == null ? -1L : key.longValue();
    }

    public void updatePet(long petId, String name, String species, String breed, int gender,
                          String birthday, Double weightKg, String avatarFile, long now) {
        jdbc.update(
                "UPDATE shared_pets SET name = ?, species = ?, breed = ?, gender = ?, "
                        + "birthday = ?, weight_kg = ?, avatar_file = ?, updated_at = ? WHERE id = ?",
                name, species, breed, gender, birthday, weightKg, avatarFile, now, petId);
    }

    public void updatePetWeight(long petId, Double weightKg, long now) {
        jdbc.update("UPDATE shared_pets SET weight_kg = ?, updated_at = ? WHERE id = ?",
                weightKg, now, petId);
    }

    public Map<String, Object> findPetById(long petId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_pets WHERE id = ?", petId);
        return rows.isEmpty() ? null : normalizePetRow(rows.get(0));
    }

    public Map<String, Object> findPetByShareCode(String shareCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_pets WHERE share_code = ?", shareCode);
        return rows.isEmpty() ? null : normalizePetRow(rows.get(0));
    }

    public List<Map<String, Object>> findPetsByUser(long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT p.*, "
                        + "(SELECT COUNT(*) FROM shared_pet_members m2 WHERE m2.pet_id = p.id) AS member_count "
                        + "FROM shared_pets p "
                        + "INNER JOIN shared_pet_members m ON m.pet_id = p.id "
                        + "WHERE m.user_id = ? "
                        + "ORDER BY p.updated_at DESC, p.id DESC",
                userId);
        return rows.stream().map(this::normalizePetRow).toList();
    }

    public boolean isMember(long petId, long userId) {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shared_pet_members WHERE pet_id = ? AND user_id = ?",
                Integer.class, petId, userId);
        return cnt != null && cnt > 0;
    }

    public void addMember(long petId, long userId, String role, long now) {
        if (!isMember(petId, userId)) {
            jdbc.update(
                    "INSERT INTO shared_pet_members (pet_id, user_id, role, joined_at) VALUES (?, ?, ?, ?)",
                    petId, userId, role, now);
        }
    }

    public List<Map<String, Object>> listMembers(long petId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT m.user_id, m.role, m.joined_at, u.username, u.nickname "
                        + "FROM shared_pet_members m "
                        + "INNER JOIN users u ON u.id = m.user_id "
                        + "WHERE m.pet_id = ? ORDER BY m.joined_at ASC",
                petId);
        return rows.stream().map(r -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", ((Number) r.get("USER_ID")).longValue());
            item.put("username", r.get("USERNAME"));
            item.put("nickname", r.get("NICKNAME"));
            item.put("role", r.get("ROLE"));
            item.put("joinedAt", ((Number) r.get("JOINED_AT")).longValue());
            return item;
        }).toList();
    }

    public long insertRecord(long petId, long authorId, String authorName, int type,
                             String title, String note, Double value, long happenAt, long now) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO shared_records (pet_id, author_id, author_name, type, title, note, "
                            + "record_value, happen_at, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, petId);
            ps.setLong(2, authorId);
            ps.setString(3, authorName);
            ps.setInt(4, type);
            ps.setString(5, title);
            ps.setString(6, note);
            if (value != null) {
                ps.setDouble(7, value);
            } else {
                ps.setNull(7, Types.DOUBLE);
            }
            ps.setLong(8, happenAt);
            ps.setLong(9, now);
            ps.setLong(10, now);
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key == null ? -1L : key.longValue();
    }

    public Map<String, Object> findRecordById(long recordId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_records WHERE id = ?", recordId);
        return rows.isEmpty() ? null : normalizeRecordRow(rows.get(0));
    }

    public void updateRecord(long recordId, int type, String title, String note,
                             Double value, long happenAt, long now) {
        jdbc.update(
                "UPDATE shared_records SET type = ?, title = ?, note = ?, record_value = ?, "
                        + "happen_at = ?, updated_at = ? WHERE id = ?",
                type, title, note, value, happenAt, now, recordId);
    }

    public void deleteRecord(long recordId) {
        jdbc.update("DELETE FROM shared_records WHERE id = ?", recordId);
    }

    public Double findLatestWeight(long petId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT record_value FROM shared_records "
                        + "WHERE pet_id = ? AND type = 3 AND record_value IS NOT NULL "
                        + "ORDER BY happen_at DESC, id DESC LIMIT 1",
                petId);
        if (rows.isEmpty() || rows.get(0).get("RECORD_VALUE") == null) {
            return null;
        }
        return ((Number) rows.get(0).get("RECORD_VALUE")).doubleValue();
    }

    public List<Map<String, Object>> listRecords(long petId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_records WHERE pet_id = ? ORDER BY happen_at DESC, id DESC",
                petId);
        return rows.stream().map(this::normalizeRecordRow).toList();
    }

    public long insertPhoto(long petId, long authorId, String authorName, String fileName,
                            String caption, long now) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO shared_photos (pet_id, author_id, author_name, file_name, caption, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, petId);
            ps.setLong(2, authorId);
            ps.setString(3, authorName);
            ps.setString(4, fileName);
            ps.setString(5, caption);
            ps.setLong(6, now);
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key == null ? -1L : key.longValue();
    }

    public Map<String, Object> findPhotoById(long photoId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_photos WHERE id = ?", photoId);
        return rows.isEmpty() ? null : normalizePhotoRow(rows.get(0));
    }

    public void deletePhoto(long photoId) {
        jdbc.update("DELETE FROM shared_photo_comments WHERE photo_id = ?", photoId);
        jdbc.update("DELETE FROM shared_photos WHERE id = ?", photoId);
    }

    public List<Map<String, Object>> listPhotos(long petId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_photos WHERE pet_id = ? ORDER BY created_at DESC, id DESC",
                petId);
        return rows.stream().map(this::normalizePhotoRow).toList();
    }

    public long insertComment(long photoId, long petId, long authorId, String authorName,
                              String content, long now) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO shared_photo_comments (photo_id, pet_id, author_id, author_name, content, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, photoId);
            ps.setLong(2, petId);
            ps.setLong(3, authorId);
            ps.setString(4, authorName);
            ps.setString(5, content);
            ps.setLong(6, now);
            return ps;
        }, kh);
        Number key = kh.getKey();
        return key == null ? -1L : key.longValue();
    }

    public Map<String, Object> findCommentById(long commentId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_photo_comments WHERE id = ?", commentId);
        return rows.isEmpty() ? null : normalizeCommentRow(rows.get(0));
    }

    public void deleteComment(long commentId) {
        jdbc.update("DELETE FROM shared_photo_comments WHERE id = ?", commentId);
    }

    public List<Map<String, Object>> listCommentsByPhoto(long photoId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_photo_comments WHERE photo_id = ? ORDER BY created_at ASC, id ASC",
                photoId);
        return rows.stream().map(this::normalizeCommentRow).toList();
    }

    public void insertActivity(long petId, long actorId, String actorName,
                               String actionType, String summary, long now) {
        jdbc.update(
                "INSERT INTO shared_activities (pet_id, actor_id, actor_name, action_type, summary, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                petId, actorId, actorName, actionType, summary, now);
        jdbc.update("UPDATE shared_pets SET updated_at = ? WHERE id = ?", now, petId);
    }

    public List<Map<String, Object>> listActivities(long petId, int limit) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM shared_activities WHERE pet_id = ? ORDER BY created_at DESC, id DESC LIMIT ?",
                petId, limit);
        return rows.stream().map(r -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", ((Number) r.get("ID")).longValue());
            item.put("petId", ((Number) r.get("PET_ID")).longValue());
            item.put("actorId", ((Number) r.get("ACTOR_ID")).longValue());
            item.put("actorName", r.get("ACTOR_NAME"));
            item.put("actionType", r.get("ACTION_TYPE"));
            item.put("summary", r.get("SUMMARY"));
            item.put("createdAt", ((Number) r.get("CREATED_AT")).longValue());
            return item;
        }).toList();
    }

    public String memberRole(long petId, long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT role FROM shared_pet_members WHERE pet_id = ? AND user_id = ?",
                petId, userId);
        return rows.isEmpty() ? null : String.valueOf(rows.get(0).get("ROLE"));
    }

    public void removeMember(long petId, long userId) {
        jdbc.update("DELETE FROM shared_pet_members WHERE pet_id = ? AND user_id = ?", petId, userId);
    }

    /** 关闭共享时连带清理该宠物在服务端的全部共享数据。 */
    public void deleteSharedPetCascade(long petId) {
        jdbc.update("DELETE FROM shared_photo_comments WHERE pet_id = ?", petId);
        jdbc.update("DELETE FROM shared_photos WHERE pet_id = ?", petId);
        jdbc.update("DELETE FROM shared_records WHERE pet_id = ?", petId);
        jdbc.update("DELETE FROM shared_activities WHERE pet_id = ?", petId);
        jdbc.update("DELETE FROM shared_pet_members WHERE pet_id = ?", petId);
        jdbc.update("DELETE FROM shared_pets WHERE id = ?", petId);
    }

    /** 文件是否属于请求者参与共享的某只宠物的照片或头像（下载鉴权用）。 */
    public boolean fileBelongsToUser(String fileName, long userId) {
        Integer photoCnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shared_photos ph "
                        + "INNER JOIN shared_pet_members m ON m.pet_id = ph.pet_id "
                        + "WHERE ph.file_name = ? AND m.user_id = ?",
                Integer.class, fileName, userId);
        if (photoCnt != null && photoCnt > 0) {
            return true;
        }
        Integer avatarCnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shared_pets p "
                        + "INNER JOIN shared_pet_members m ON m.pet_id = p.id "
                        + "WHERE p.avatar_file = ? AND m.user_id = ?",
                Integer.class, fileName, userId);
        return avatarCnt != null && avatarCnt > 0;
    }

    private Map<String, Object> normalizePetRow(Map<String, Object> r) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", ((Number) r.get("ID")).longValue());
        item.put("shareCode", r.get("SHARE_CODE"));
        item.put("creatorId", ((Number) r.get("CREATOR_ID")).longValue());
        item.put("name", r.get("NAME"));
        item.put("species", r.get("SPECIES"));
        item.put("breed", r.get("BREED"));
        item.put("gender", ((Number) r.get("GENDER")).intValue());
        item.put("birthday", r.get("BIRTHDAY"));
        item.put("weightKg", r.get("WEIGHT_KG") == null ? null : ((Number) r.get("WEIGHT_KG")).doubleValue());
        item.put("avatarFile", r.get("AVATAR_FILE"));
        item.put("createdAt", ((Number) r.get("CREATED_AT")).longValue());
        item.put("updatedAt", ((Number) r.get("UPDATED_AT")).longValue());
        if (r.containsKey("MEMBER_COUNT") && r.get("MEMBER_COUNT") != null) {
            item.put("memberCount", ((Number) r.get("MEMBER_COUNT")).intValue());
        }
        return item;
    }

    private Map<String, Object> normalizeRecordRow(Map<String, Object> r) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", ((Number) r.get("ID")).longValue());
        item.put("petId", ((Number) r.get("PET_ID")).longValue());
        item.put("authorId", ((Number) r.get("AUTHOR_ID")).longValue());
        item.put("authorName", r.get("AUTHOR_NAME"));
        item.put("type", ((Number) r.get("TYPE")).intValue());
        item.put("title", r.get("TITLE"));
        item.put("note", r.get("NOTE"));
        item.put("value", r.get("RECORD_VALUE") == null ? null : ((Number) r.get("RECORD_VALUE")).doubleValue());
        item.put("happenAt", ((Number) r.get("HAPPEN_AT")).longValue());
        item.put("createdAt", ((Number) r.get("CREATED_AT")).longValue());
        item.put("updatedAt", ((Number) r.get("UPDATED_AT")).longValue());
        return item;
    }

    private Map<String, Object> normalizePhotoRow(Map<String, Object> r) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", ((Number) r.get("ID")).longValue());
        item.put("petId", ((Number) r.get("PET_ID")).longValue());
        item.put("authorId", ((Number) r.get("AUTHOR_ID")).longValue());
        item.put("authorName", r.get("AUTHOR_NAME"));
        item.put("fileName", r.get("FILE_NAME"));
        item.put("caption", r.get("CAPTION"));
        item.put("createdAt", ((Number) r.get("CREATED_AT")).longValue());
        return item;
    }

    private Map<String, Object> normalizeCommentRow(Map<String, Object> r) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", ((Number) r.get("ID")).longValue());
        item.put("photoId", ((Number) r.get("PHOTO_ID")).longValue());
        item.put("petId", ((Number) r.get("PET_ID")).longValue());
        item.put("authorId", ((Number) r.get("AUTHOR_ID")).longValue());
        item.put("authorName", r.get("AUTHOR_NAME"));
        item.put("content", r.get("CONTENT"));
        item.put("createdAt", ((Number) r.get("CREATED_AT")).longValue());
        return item;
    }
}
