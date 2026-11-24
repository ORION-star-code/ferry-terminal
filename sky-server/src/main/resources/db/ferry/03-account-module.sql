USE ferry_terminal;

-- 保留历史订单关联，并将删除账号排除在登录和账号列表之外。
SET @add_deleted_at = IF(
    EXISTS (SELECT 1 FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'ferry_user' AND column_name = 'deleted_at'),
    'SELECT 1',
    'ALTER TABLE ferry_user ADD COLUMN deleted_at DATETIME(6) NULL'
);
PREPARE account_migration FROM @add_deleted_at;
EXECUTE account_migration;
DEALLOCATE PREPARE account_migration;

-- 保存令牌摘要和 UTC 到期时间，业务日志和表中不保留原始令牌。
CREATE TABLE IF NOT EXISTS ferry_session (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    user_id BIGINT UNSIGNED NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    INDEX ix_session_user (user_id, expires_at),
    INDEX ix_session_expiry (expires_at),
    FOREIGN KEY (user_id) REFERENCES ferry_user(id) ON DELETE CASCADE
);
