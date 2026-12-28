-- 爪印 · 用户与登录令牌
-- 每次启动都会执行，统一用 IF NOT EXISTS，保证可重复运行

CREATE TABLE IF NOT EXISTS users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(32)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    nickname      VARCHAR(32)  NOT NULL,
    created_at    TIMESTAMP    NOT NULL,
    CONSTRAINT uk_users_username UNIQUE (username)
);

CREATE TABLE IF NOT EXISTS auth_tokens (
    token      VARCHAR(64) PRIMARY KEY,
    user_id    BIGINT    NOT NULL,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_tokens_user ON auth_tokens (user_id);

-- 共享养宠：宠物主表（6位邀请码）
CREATE TABLE IF NOT EXISTS shared_pets (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    share_code  VARCHAR(12)  NOT NULL,
    creator_id  BIGINT       NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    species     VARCHAR(32)  NOT NULL,
    breed       VARCHAR(64),
    gender      INT          NOT NULL DEFAULT 0,
    birthday    VARCHAR(32),
    weight_kg   DOUBLE,
    avatar_file VARCHAR(128),
    created_at  BIGINT       NOT NULL,
    updated_at  BIGINT       NOT NULL,
    CONSTRAINT uk_shared_pets_code UNIQUE (share_code)
);

-- 共享养宠成员关系
CREATE TABLE IF NOT EXISTS shared_pet_members (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    pet_id    BIGINT      NOT NULL,
    user_id   BIGINT      NOT NULL,
    role      VARCHAR(16) NOT NULL,
    joined_at BIGINT      NOT NULL,
    CONSTRAINT uk_shared_member UNIQUE (pet_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_shared_members_user ON shared_pet_members (user_id);

-- 共享宠物成长记录
CREATE TABLE IF NOT EXISTS shared_records (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    pet_id       BIGINT       NOT NULL,
    author_id    BIGINT       NOT NULL,
    author_name  VARCHAR(64)  NOT NULL,
    type         INT          NOT NULL,
    title        VARCHAR(128) NOT NULL,
    note         VARCHAR(512),
    record_value DOUBLE,
    happen_at    BIGINT       NOT NULL,
    created_at   BIGINT       NOT NULL,
    updated_at   BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_shared_records_pet ON shared_records (pet_id, happen_at DESC);

-- 共享宠物相册
CREATE TABLE IF NOT EXISTS shared_photos (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    pet_id      BIGINT       NOT NULL,
    author_id   BIGINT       NOT NULL,
    author_name VARCHAR(64)  NOT NULL,
    file_name   VARCHAR(128) NOT NULL,
    caption     VARCHAR(256),
    created_at  BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_shared_photos_pet ON shared_photos (pet_id, created_at DESC);

-- 共享照片留言
CREATE TABLE IF NOT EXISTS shared_photo_comments (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    photo_id    BIGINT       NOT NULL,
    pet_id      BIGINT       NOT NULL,
    author_id   BIGINT       NOT NULL,
    author_name VARCHAR(64)  NOT NULL,
    content     VARCHAR(512) NOT NULL,
    created_at  BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_shared_comments_photo ON shared_photo_comments (photo_id, created_at ASC);

-- 共享操作变更日志（精确记录谁在什么时候改了什么）
CREATE TABLE IF NOT EXISTS shared_activities (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    pet_id      BIGINT       NOT NULL,
    actor_id    BIGINT       NOT NULL,
    actor_name  VARCHAR(64)  NOT NULL,
    action_type VARCHAR(32)  NOT NULL,
    summary     VARCHAR(512) NOT NULL,
    created_at  BIGINT       NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_shared_activities_pet ON shared_activities (pet_id, created_at DESC);
