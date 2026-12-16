-- =====================================================================
-- 运营成本补录表（按月）
-- ---------------------------------------------------------------------
-- 用途：按月补录运营成本值与运营成本比例
--
-- 口径：
--   period_month          月份（存当月 1 号，YYYY-MM-01）
--   operating_cost        运营成本值（元/月）
--   operating_cost_ratio  运营成本比例（小数，0.05 = 5%）
--   scheme_code           方案编码，GLOBAL = 全行通用
--
-- 主键：{scheme_code}_{YYYYMM}
-- 唯一键含 id 段，配合软删时改写 id（原 id → 原id#DEL{微秒}{随机}），
-- 使「录入 → 删除 → 重录同月」可正常进行，同时保留删除时点可追溯。
--
-- 说明：Java 版与 Python 版共用 prcp_db 同一张表，本脚本为两版共用的建表依据。
-- =====================================================================

DROP TABLE IF EXISTS `prcp_operating_cost`;

CREATE TABLE `prcp_operating_cost` (
  `id` VARCHAR(64) NOT NULL COMMENT '主键 {scheme_code}_{YYYYMM}；软删时改写为 {原id}#DEL{微秒}{随机}',
  `scheme_id` BIGINT NULL COMMENT '账户册方案ID',
  `scheme_code` VARCHAR(32) NOT NULL DEFAULT 'GLOBAL' COMMENT '方案编码，GLOBAL=全行通用',
  `period_month` DATE NOT NULL COMMENT '月份（当月1号）',
  `operating_cost` DECIMAL(20,4) NOT NULL DEFAULT 0.0000 COMMENT '运营成本值（元/月）',
  `operating_cost_ratio` DECIMAL(12,8) DEFAULT NULL COMMENT '运营成本比例（小数，0.05=5%）',
  `remark` VARCHAR(255) DEFAULT NULL COMMENT '备注',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态',
  `is_deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_by` BIGINT NULL COMMENT '创建人',
  `updated_by` BIGINT NULL COMMENT '更新人',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scheme_month_id` (`scheme_code`, `period_month`, `is_deleted`, `id`),
  KEY `idx_period` (`period_month`),
  KEY `idx_scheme` (`scheme_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='运营成本补录表（按月）';

-- ── 基线数据：与 citideepalm accounts.json 的 operating_cost.monthly_total 对齐
--     （10733000000.0 元/月 = 107.33 亿/月）
INSERT INTO `prcp_operating_cost`
  (id, scheme_code, period_month, operating_cost, operating_cost_ratio, remark, status, is_deleted)
VALUES
  ('GLOBAL_202601', 'GLOBAL', '2026-01-01', 10733000000.0000, 0.00020000,
   '基线：与引擎 accounts.json monthly_total 对齐', 'ACTIVE', 0);
