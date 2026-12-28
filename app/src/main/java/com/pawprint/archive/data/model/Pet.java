package com.pawprint.archive.data.model;

/**
 * 宠物档案实体（对应本地 SQLite 的 pets 表）。
 */
public class Pet {

    public static final int GENDER_UNKNOWN = 0;
    public static final int GENDER_MALE = 1;
    public static final int GENDER_FEMALE = 2;

    public long id;
    public long ownerId;
    public long remoteId;
    public String shareCode;
    public boolean isShared;
    public int memberCount = 1;
    public String name;
    public String species;
    public String breed;
    public int gender;
    public String birthday;
    public Double weightKg;
    public String avatarPath;
    public long createdAt;
    public long updatedAt;
}
