/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_esg_scheme` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_code` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `scheme_name` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `description` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `data_source` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CNYBOND',
  `start_date` date DEFAULT NULL,
  `end_date` date DEFAULT NULL,
  `n_factors` int NOT NULL DEFAULT '3',
  `maturities_json` json NOT NULL,
  `n_scenarios` int NOT NULL DEFAULT '1000',
  `n_steps` int NOT NULL DEFAULT '120',
  `seed` int NOT NULL DEFAULT '42',
  `initial_yields_json` json DEFAULT NULL,
  `status` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT',
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scheme_code` (`scheme_code`,`is_deleted`),
  KEY `idx_status` (`status`,`is_deleted`),
  KEY `idx_source` (`data_source`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ESG 工厂方案配置';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_esg_curve_point` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `curve_date` date NOT NULL,
  `source` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `description` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `curve_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SPOT' COMMENT '曲线口径：SVENSSON 参数化 / SPOT 点值',
  `tenor_months` int DEFAULT NULL COMMENT '期限（月），SPOT 行有效',
  `spot_percent` decimal(20,9) DEFAULT NULL COMMENT '即期收益率（%），SPOT 行有效',
  `quote_convention` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '报价口径声明',
  `source_file` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源文件',
  `source_sha256` char(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '来源文件指纹',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_curve` (`source`,`curve_date`,`is_deleted`,`tenor_months`),
  KEY `idx_curve_date` (`curve_date`),
  KEY `idx_curve_src_type` (`source`,`curve_type`,`tenor_months`,`curve_date`)
) ENGINE=InnoDB AUTO_INCREMENT=76073 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='中债国债即期曲线点值表 (曲线日 × 期限 × 即期收益率, SPOT 口径)';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_esg_bridge_package` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `package_code` varchar(40) NOT NULL COMMENT '桥接包编码 BRG_xxx',
  `scheme_id` bigint DEFAULT NULL COMMENT '关联 PRCP ESG 方案（可空=手工触发）',
  `source_csv_path` varchar(512) NOT NULL COMMENT '导出的 16 期限历史 CSV 路径',
  `market_pt_path` varchar(512) DEFAULT NULL COMMENT 'citideepalm 产出的 market .pt 路径',
  `generator` varchar(64) DEFAULT NULL COMMENT 'CNY_forward_HJM_PCA_5f_research',
  `currency` varchar(8) NOT NULL DEFAULT 'CNY',
  `units` varchar(32) DEFAULT NULL COMMENT 'annual_decimal_yield',
  `horizon_months` int DEFAULT NULL,
  `n_scenarios` int DEFAULT NULL,
  `n_factors` int DEFAULT NULL,
  `seed` bigint DEFAULT NULL,
  `tenor_count` int DEFAULT NULL COMMENT '产出期限点数（360）',
  `paths_shape_json` json DEFAULT NULL COMMENT '[N, T+1, 360]',
  `metadata_json` json DEFAULT NULL COMMENT 'citideepalm metadata 全量',
  `y1m_mean` double DEFAULT NULL COMMENT '抽检：1M 期限终值均值（年化小数）',
  `y30y_mean` double DEFAULT NULL COMMENT '抽检：30Y 期限终值均值',
  `y1m_p10` double DEFAULT NULL,
  `y1m_p50` double DEFAULT NULL,
  `y1m_p90` double DEFAULT NULL,
  `file_bytes` bigint DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/SUCCESS/FAILED',
  `error_message` text,
  `duration_ms` int DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pkg_code` (`package_code`),
  KEY `idx_scheme` (`scheme_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=39 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='citideepalm 情景包（PRCP 桥接）';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_esg_bridge_pca` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `package_id` int NOT NULL COMMENT '桥接包 ID',
  `factor_index` tinyint NOT NULL COMMENT '主成分序号 1..3',
  `factor_label` varchar(32) NOT NULL DEFAULT '' COMMENT 'level/slope/curvature',
  `tenor_months` int NOT NULL COMMENT '期限（月）1..180',
  `loading` decimal(20,10) DEFAULT NULL COMMENT '主成分载荷',
  `mean_rate` decimal(20,10) DEFAULT NULL COMMENT '该期限平均收益率（小数）',
  `explained_variance_ratio` decimal(12,10) DEFAULT NULL COMMENT '解释方差占比',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_pkg_factor` (`package_id`,`factor_index`),
  KEY `idx_pkg_tenor` (`package_id`,`tenor_months`)
) ENGINE=InnoDB AUTO_INCREMENT=9721 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ESG桥接 PCA 因子分析';
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `prcp_esg_run` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scheme_id` bigint NOT NULL,
  `scheme_code` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `run_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `status` varchar(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SUCCESS',
  `params_json` json DEFAULT NULL,
  `output_json` json DEFAULT NULL,
  `file_path` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `duration_ms` int DEFAULT NULL,
  `error_message` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `created_by` bigint DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_run_scheme` (`scheme_id`,`run_type`),
  KEY `idx_run_status` (`status`),
  KEY `idx_run_created` (`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=63 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ESG 工厂运行历史';
/*!40101 SET character_set_client = @saved_cs_client */;
