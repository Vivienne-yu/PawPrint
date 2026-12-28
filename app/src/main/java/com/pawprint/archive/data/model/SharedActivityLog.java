package com.pawprint.archive.data.model;

/**
 * 共享养宠操作变更动态日志实体（记录「谁在什么时候修改了什么」）。
 */
public class SharedActivityLog {
    public long id;
    public long actorId;
    public String actorName;
    public String actionType;
    public String summary;
    public long createdAt;
}
