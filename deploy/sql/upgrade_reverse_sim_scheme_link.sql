-- ==========================================================
-- PRCP 升级 V2：测算方案关联新业务模拟方案
-- 日期：2026-12-31
-- 用途：prcp_reverse_scheme 增加 sim_scheme_id，关联 prcp_sim_scheme.id
--        使反算方案可挂在某个新业务模拟方案上（以该方案的余额/期限分布为输入）
-- ==========================================================

-- 1. 增加列（幂等：已存在则跳过）
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'prcp_reverse_scheme'
       AND COLUMN_NAME  = 'sim_scheme_id'
);
SET @sql := IF(@col_exists = 0,
    'ALTER TABLE prcp_reverse_scheme
       ADD COLUMN `sim_scheme_id` bigint DEFAULT NULL
         COMMENT ''关联新业务模拟方案 id（prcp_sim_scheme.id，可空）''',
    'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 2. 增加索引（幂等）
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'prcp_reverse_scheme'
       AND INDEX_NAME    = 'idx_sim_scheme_id'
);
SET @sql := IF(@idx_exists = 0,
    'ALTER TABLE prcp_reverse_scheme ADD KEY `idx_sim_scheme_id` (`sim_scheme_id`)',
    'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 3. 验证
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_COMMENT
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME   = 'prcp_reverse_scheme'
   AND COLUMN_NAME  = 'sim_scheme_id';
