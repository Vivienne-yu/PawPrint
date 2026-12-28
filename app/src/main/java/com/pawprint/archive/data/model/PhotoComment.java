package com.pawprint.archive.data.model;

/**
 * 宠物相册照片下的单条留言实体（对应 photo_comments 表）。
 */
public class PhotoComment {
    public long id;
    public long remoteId;
    public long photoId;
    public long authorId;
    public String authorName;
    public String content;
    public long createdAt;
}
