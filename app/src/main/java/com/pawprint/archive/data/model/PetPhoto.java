package com.pawprint.archive.data.model;

/**
 * 宠物相册照片实体（对应 pet_photos 表）。
 */
public class PetPhoto {
    public long id;
    public long remoteId;
    public long petId;
    public long ownerId;
    public String authorName;
    public String localPath;
    public String remoteUrl;
    public String caption;
    public long createdAt;

    /** 联表统计的留言条数（不直接落表）。 */
    public int commentCount;
}
