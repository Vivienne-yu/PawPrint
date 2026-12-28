package com.pawprint.archive.data.model;

/**
 * 宠物成长记录实体（对应本地 SQLite 的 records 表）。
 */
public class PetRecord {

    public static final int TYPE_VACCINE = 1;
    public static final int TYPE_DEWORM = 2;
    public static final int TYPE_WEIGHT = 3;
    public static final int TYPE_VET = 4;
    public static final int TYPE_NOTE = 5;

    public long id;
    public long petId;
    public long remoteId;
    public String authorName;
    public int type;
    public String title;
    public String note;
    public Double value;
    public long happenAt;
    public long createdAt;

    /** 仅用于跨宠物汇总展示（JOIN pets 查询填充，不落表）。 */
    public String petName;
}
