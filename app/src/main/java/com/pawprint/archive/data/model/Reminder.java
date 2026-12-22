package com.pawprint.archive.data.model;

/**
 * 宠物提醒实体（对应本地 SQLite 的 reminders 表）。
 */
public class Reminder {

    public static final int TYPE_VACCINE = 1;
    public static final int TYPE_DEWORM = 2;
    public static final int TYPE_BIRTHDAY = 3;
    public static final int TYPE_GROOM = 4;
    public static final int TYPE_OTHER = 5;

    public long id;
    public long ownerId;
    public long petId;
    public int type;
    public String title;
    public long nextAt;
    public int repeatDays;
    public boolean enabled;
    public boolean notified;
    public long createdAt;

    /** JOIN pets 查询得到的展示字段，不落表。 */
    public String petName;
}
