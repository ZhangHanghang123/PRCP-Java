-- ============================================================================
--  PRCP 指标相关 — 表结构脚本 (DDL)
-- ============================================================================
--  生成日期: 2026-12-22
--  数据源: 生产库 prcp_db (43.143.253.186) — mysqldump 8.0.46 直出
--  覆盖范围: 11 张指标相关表
--
--    指标体系 (6 张)
--      prcp_kpi_scheme          指标方案 (SCH_REG_2026 等)
--      prcp_kpi_definition      指标定义 (含公式 / 取数方式 / 展示配置)
--      prcp_kpi_value           指标值 (按日期 + 版本, 含试算分数)
--      prcp_kpi_score_rule      评分规则 (PIECEWISE / LINEAR, 含 higher_is_better)
--      prcp_kpi_score_segment   评分分段区间 (0-500 分制的逐段切分)
--      prcp_kpi_calc_rule       指标取数逻辑 (分子/分母 = 账户册节点, 当前为空表)
--
--    报表项体系 (3 张) — 指标公式引用的报表表项
--      prcp_rpt_report          报表定义 (6 类)
--      prcp_rpt_item            报表表项 (树形)
--      prcp_rpt_value           报表表项月度值
--
--    计量系数 (2 张) — 节点级指标系数, 驾驶舱指标矩阵的数据源
--      prcp_metric_item         指标项定义 (6 类)
--      prcp_metric_coefficient  指标计量系数 (7,962 行)
--
--  ⚠️ 本脚本含 DROP TABLE, 执行会**清空**这 11 张表的数据
--     数据脚本: 02_metric_data.sql
--  ⚠️ 备份: mysqldump -uprcp -pPrcp@2026 prcp_db prcp_% > prcp_backup_20261222.sql
-- ============================================================================


/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_scheme` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_code` varchar(32) NOT NULL,
  `scheme_name` varchar(64) NOT NULL,
  `description` text,
  `kpi_count` int DEFAULT '0',
  `status` varchar(16) DEFAULT 'ACTIVE',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `scheme_code` (`scheme_code`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标方案';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_definition` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_id` bigint DEFAULT NULL,
  `indicator_type` tinyint(1) NOT NULL DEFAULT '1' COMMENT '1=公式指标 2=函数指标',
  `kpi_code` varchar(32) NOT NULL,
  `kpi_name` varchar(64) NOT NULL,
  `rpt_id` bigint NOT NULL,
  `formula` text,
  `script_path` varchar(255) DEFAULT NULL COMMENT '函数指标：脚本路径，相对 backend/',
  `script_name` varchar(128) DEFAULT NULL COMMENT '函数指标：脚本内的入口函数名，默认 calc',
  `calc_unit` varchar(16) DEFAULT 'PERCENT',
  `formula_desc` text,
  `threshold_min` decimal(20,6) DEFAULT NULL,
  `threshold_max` decimal(20,6) DEFAULT NULL,
  `status` varchar(16) DEFAULT 'ACTIVE',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `is_scored` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否参与评分：1=参与(须配score_rule) 0=只计算不评分',
  `value_source` varchar(24) NOT NULL DEFAULT 'ENGINE_METRIC' COMMENT '取数方式：ENGINE_METRIC/BS_CATEGORY_SUM/NODE_WEIGHTED_RATE/KPI_VALUE',
  `source_params` json DEFAULT NULL COMMENT '取数参数，如 {"category":"ASSET"}',
  `metric_code` varchar(32) DEFAULT NULL COMMENT '引擎指标码，对齐 prcp_metric_coefficient.metric_code',
  `display_order` int NOT NULL DEFAULT '999' COMMENT '展示顺序，决定默认前8个',
  `is_displayable` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否可上首页卡片区',
  `display_group` varchar(16) DEFAULT 'REG' COMMENT 'BS=资产负债类 REG=监管类',
  `color` varchar(16) DEFAULT NULL COMMENT '卡片配色，空则按 display_group 取默认',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scheme_code` (`scheme_id`,`kpi_code`),
  KEY `idx_rpt` (`rpt_id`),
  KEY `idx_code` (`kpi_code`),
  KEY `idx_scheme` (`scheme_id`)
) ENGINE=InnoDB AUTO_INCREMENT=18 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标定义（含公式）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_value` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `kpi_id` bigint NOT NULL,
  `data_date` date NOT NULL,
  `version` varchar(32) NOT NULL DEFAULT 'V1.0',
  `current_value` decimal(20,6) DEFAULT NULL,
  `prev_value` decimal(20,6) DEFAULT NULL,
  `prev_year_value` decimal(20,6) DEFAULT NULL,
  `calc_source` varchar(16) DEFAULT 'MANUAL',
  `calc_log` longtext,
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `score` decimal(8,2) DEFAULT NULL COMMENT '试算分数（来自 prcp_kpi_score_rule）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kpi_date_ver` (`kpi_id`,`data_date`,`version`),
  KEY `idx_date` (`data_date`),
  KEY `idx_version` (`version`)
) ENGINE=InnoDB AUTO_INCREMENT=79 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标值（按日期+版本）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_score_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_id` bigint NOT NULL,
  `kpi_id` bigint NOT NULL,
  `rule_name` varchar(128) NOT NULL,
  `calc_method` varchar(16) DEFAULT 'PIECEWISE',
  `total_score` decimal(8,2) DEFAULT '100.00',
  `higher_is_better` tinyint(1) DEFAULT '1',
  `description` text,
  `status` varchar(16) DEFAULT 'ACTIVE',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kpi_rule` (`kpi_id`,`rule_name`,`is_deleted`),
  KEY `idx_scheme` (`scheme_id`),
  KEY `idx_kpi` (`kpi_id`)
) ENGINE=InnoDB AUTO_INCREMENT=9034 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标评分规则';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_score_segment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `rule_id` bigint NOT NULL,
  `seg_order` int NOT NULL DEFAULT '0',
  `min_value` decimal(20,6) DEFAULT NULL,
  `max_value` decimal(20,6) DEFAULT NULL,
  `score` decimal(8,2) NOT NULL,
  `score_min` decimal(8,2) DEFAULT NULL COMMENT '最小值分数（下界 min_value 处的得分），NULL 表示不启用段内插值',
  `segment_desc` varchar(255) DEFAULT NULL,
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_rule` (`rule_id`,`seg_order`)
) ENGINE=InnoDB AUTO_INCREMENT=2085 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='评分规则的分段区间';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_kpi_calc_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_id` bigint NOT NULL,
  `kpi_id` bigint NOT NULL,
  `numerator_json` longtext COMMENT '分子：coa_node_id 列表',
  `denominator_json` longtext COMMENT '分母：coa_node_id 列表',
  `calc_unit` varchar(16) DEFAULT 'PERCENT' COMMENT 'PERCENT|RATIO|AMOUNT',
  `calc_method` varchar(32) DEFAULT 'RATIO' COMMENT 'RATIO|DIFF|SUM|AVG',
  `description` text,
  `status` varchar(16) DEFAULT 'ACTIVE',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scheme_kpi` (`scheme_id`,`kpi_id`,`is_deleted`),
  KEY `idx_scheme` (`scheme_id`),
  KEY `idx_kpi` (`kpi_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标取数逻辑（分子/分母 = 账户册节点）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_rpt_report` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `report_code` varchar(32) NOT NULL,
  `report_name` varchar(64) NOT NULL,
  `report_type` varchar(16) NOT NULL,
  `scheme_id` bigint NOT NULL,
  `description` text,
  `item_count` int DEFAULT '0',
  `status` varchar(16) DEFAULT 'ACTIVE',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `report_code` (`report_code`),
  KEY `idx_type` (`report_type`),
  KEY `idx_scheme` (`scheme_id`)
) ENGINE=InnoDB AUTO_INCREMENT=20 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表定义（6 类）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_rpt_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `report_id` bigint NOT NULL,
  `category` varchar(32) DEFAULT NULL,
  `item_code` varchar(32) NOT NULL,
  `item_name` varchar(64) NOT NULL,
  `parent_id` bigint DEFAULT NULL,
  `item_level` int DEFAULT '1',
  `data_type` varchar(16) DEFAULT 'DECIMAL',
  `formula` text,
  `coa_node_ids` json DEFAULT NULL,
  `path` varchar(255) DEFAULT NULL,
  `sort_order` int DEFAULT '0',
  `status` varchar(16) DEFAULT 'ACTIVE',
  `description` text,
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_report_code_name` (`report_id`,`item_code`,`item_name`),
  KEY `idx_parent` (`parent_id`),
  KEY `idx_report` (`report_id`),
  KEY `idx_path` (`path`),
  KEY `idx_category` (`category`)
) ENGINE=InnoDB AUTO_INCREMENT=427 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表表项（树形）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_rpt_value` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `item_id` bigint NOT NULL,
  `data_date` date NOT NULL,
  `value` decimal(20,6) DEFAULT '0.000000',
  `source` varchar(32) DEFAULT 'MANUAL' COMMENT 'MANUAL|CALC|IMPORT',
  `calc_log` longtext,
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_item_date` (`item_id`,`data_date`,`is_deleted`),
  KEY `idx_item` (`item_id`),
  KEY `idx_date` (`data_date`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报表表项月度值（数据维护）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_metric_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `category` varchar(20) NOT NULL COMMENT 'FINANCIAL/PARAM/SCALE/PRICE/FEE/RWA',
  `code` varchar(50) NOT NULL COMMENT '原始指标编码（可能重复）',
  `name` varchar(200) NOT NULL COMMENT '指标名称',
  `level` int NOT NULL DEFAULT '1' COMMENT '层级 1-5',
  `parent_code` varchar(50) DEFAULT NULL COMMENT '父指标编码',
  `path` varchar(500) DEFAULT NULL COMMENT '物化路径 /001/001001/...',
  `is_leaf` tinyint(1) DEFAULT '0' COMMENT '是否叶子节点',
  `sort_order` int DEFAULT '0' COMMENT '同级排序',
  `description` text,
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_cat_code` (`category`,`code`),
  KEY `idx_cat_parent` (`category`,`parent_code`),
  KEY `idx_cat_level` (`category`,`level`)
) ENGINE=InnoDB AUTO_INCREMENT=194 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='6 类指标项定义';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_metric_coefficient` (
  `id` varchar(128) NOT NULL,
  `scheme_id` int DEFAULT NULL COMMENT '★账户册方案 id（prcp_coa_scheme.id），非指标方案',
  `scheme_code` varchar(64) DEFAULT NULL COMMENT '★账户册方案编码（prcp_coa_scheme.scheme_code），非指标方案',
  `node_id` int NOT NULL COMMENT '账户册节点 id',
  `node_code` varchar(64) NOT NULL COMMENT '账户册编码',
  `metric_type` varchar(32) NOT NULL COMMENT '指标类型（字典 METRIC_TYPE）',
  `metric_code` varchar(32) NOT NULL COMMENT '指标码值（与 metric_type 一致）',
  `data_date` date NOT NULL COMMENT '数据日期',
  `current_value` decimal(20,6) DEFAULT '0.000000' COMMENT '当前值',
  `y1_value` decimal(20,6) DEFAULT '0.000000' COMMENT '未来一年值',
  `y2_value` decimal(20,6) DEFAULT '0.000000' COMMENT '未来两年值',
  `y3_value` decimal(20,6) DEFAULT '0.000000' COMMENT '未来三年值',
  `y4_value` decimal(20,6) DEFAULT '0.000000' COMMENT '未来四年值',
  `y5_value` decimal(20,6) DEFAULT '0.000000' COMMENT '未来五年值',
  `unit` varchar(16) DEFAULT 'PERCENT' COMMENT '计量单位（字典 METRIC_UNIT）',
  `description` varchar(500) DEFAULT NULL COMMENT '备注',
  `status` varchar(16) DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DISABLED',
  `is_deleted` tinyint(1) DEFAULT '0',
  `created_by` int DEFAULT NULL,
  `updated_by` int DEFAULT NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mc_unique` (`scheme_code`,`node_code`,`metric_code`,`data_date`,`is_deleted`),
  KEY `idx_mc_scheme_date` (`scheme_id`,`data_date`),
  KEY `idx_mc_node_date` (`node_id`,`data_date`),
  KEY `idx_mc_metric_type` (`metric_type`,`data_date`),
  KEY `idx_mc_updated` (`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='指标计量系数维护';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

