# PRCP 模块数据导出（prcp_data）

> 从生产库 `prcp_db` 直出的**全量数据**导出脚本，按表拆分为独立文件。

## 导出信息

| 项 | 值 |
|---|---|
| 数据源 | 生产库 `prcp_db`（43.143.253.186:3306） |
| 数据库版本 | MySQL 8.0.46-0ubuntu0.24.04.3 |
| 导出日期 | 2026-12-22 |
| 表数量 | 66 张（60 张 `prcp_*` + 6 张 `sys_*`） |
| 总行数 | 231,184 行 |
| 原始体积 | 251,309,465 字节（约 240 MB） |
| 压缩包 | `prcp_data_export.tar.gz`（32 MB，压缩率约 13:1） |
| 打包 MD5 | `822832a470ae4ac8ca61622acb853ee8` |
| 换行符 | 纯 LF（已验证 CR 计数 = 0） |
| 字符集 | utf8mb4 / 二进制字段 hex-blob |

## 文件结构

```
prcp_data/
├── README.md                    # 本文件
├── prcp_data_export.tar.gz      # 66 个 SQL 的压缩包（便于整体传输）
├── _rowcount.txt                # 逐表行数比对记录（生产库 vs 还原库）
└── data/
    ├── prcp_cet1_param.sql
    ├── prcp_coa_node.sql
    └── ... 共 66 个文件，一表一文件
```

## 表清单与行数

| 业务分组 | 表数 | 行数 |
|---|---:|---:|
| COA 科目 | 2 | 58 |
| ESG 情景与曲线 | 11 | 82,774 |
| KPI | 7 | 1,561 |
| 其他 | 1 | 3 |
| 利率 (rate) | 3 | 102 |
| 参数补录 | 7 | 344 |
| 反算 (reverse) | 6 | 6,346 |
| 基础数据 | 5 | 10,197 |
| 报表 (rpt) | 3 | 207 |
| 指标 (metric) | 2 | 8,474 |
| 新业务模拟 (sim) | 7 | 120,952 |
| 模型 (model) | 5 | 41 |
| 系统 (sys) | 7 | 125 |
| **合计** | **66** | **231,184** |

### 明细

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|

**COA 科目**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_coa_node` | 57 | 13 KB | ✅ |
| `prcp_coa_scheme` | 1 | 1 KB | ✅ |

**ESG 情景与曲线**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_esg_account_config` | 35 | 22 KB | ✅ |
| `prcp_esg_bridge_final` | 176 | 16 KB | ✅ |
| `prcp_esg_bridge_month` | 5,328 | 605 KB | ✅ |
| `prcp_esg_bridge_package` | 2 | 7 KB | ✅ |
| `prcp_esg_bridge_pca` | 1,080 | 96 KB | ✅ |
| `prcp_esg_bridge_result` | 5 | 2 KB | ✅ |
| `prcp_esg_curve_point` | 76,072 | 24.9 MB | ✅ |
| `prcp_esg_decision_bucket` | 65 | 9 KB | ✅ |
| `prcp_esg_run` | 5 | 19 KB | ✅ |
| `prcp_esg_scenario` | 1 | 204 KB | ✅ |
| `prcp_esg_scheme` | 5 | 2 KB | ✅ |

**KPI**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_kpi_calc_rule` | 0 | 1 KB | ✅ |
| `prcp_kpi_definition` | 14 | 5 KB | ✅ |
| `prcp_kpi_scheme` | 2 | 1 KB | ✅ |
| `prcp_kpi_score_rule` | 31 | 9 KB | ✅ |
| `prcp_kpi_score_segment` | 1,396 | 151 KB | ✅ |
| `prcp_kpi_score_segment_bak_20261022` | 110 | 12 KB | ✅ |
| `prcp_kpi_value` | 8 | 2 KB | ✅ |

**其他**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_model` | 3 | 2 KB | ✅ |

**利率 (rate)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_rate_curv` | 88 | 17 KB | ✅ |
| `prcp_rate_point` | 8 | 3 KB | ✅ |
| `prcp_rate_scheme` | 6 | 2 KB | ✅ |

**参数补录**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_cet1_param` | 57 | 16 KB | ✅ |
| `prcp_eve_param` | 57 | 14 KB | ✅ |
| `prcp_lcr_param` | 57 | 14 KB | ✅ |
| `prcp_nim_param` | 57 | 15 KB | ✅ |
| `prcp_nsfr_param` | 57 | 12 KB | ✅ |
| `prcp_operating_cost` | 2 | 1 KB | ✅ |
| `prcp_roe_param` | 57 | 14 KB | ✅ |

**反算 (reverse)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_reverse_result` | 6,044 | 605 KB | ✅ |
| `prcp_reverse_run` | 23 | 12 KB | ✅ |
| `prcp_reverse_run_log` | 229 | 30 KB | ✅ |
| `prcp_reverse_run_round` | 26 | 28 KB | ✅ |
| `prcp_reverse_scheme` | 5 | 2 KB | ✅ |
| `prcp_reverse_target` | 19 | 4 KB | ✅ |

**基础数据**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_data_balance` | 0 | 1 KB | ✅ |
| `prcp_data_basic` | 57 | 135 KB | ✅ |
| `prcp_data_basic_bucket_bak_20261021` | 57 | 67 KB | ✅ |
| `prcp_data_maint_value` | 0 | 1 KB | ✅ |
| `prcp_data_reverse` | 10,083 | 11.3 MB | ✅ |

**报表 (rpt)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_rpt_item` | 196 | 35 KB | ✅ |
| `prcp_rpt_report` | 7 | 2 KB | ✅ |
| `prcp_rpt_value` | 4 | 1 KB | ✅ |

**指标 (metric)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_metric_coefficient` | 8,281 | 2.0 MB | ✅ |
| `prcp_metric_item` | 193 | 29 KB | ✅ |

**新业务模拟 (sim)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_sim_growth_config` | 73 | 22 KB | ✅ |
| `prcp_sim_node_config` | 74 | 10 KB | ✅ |
| `prcp_sim_result` | 119,643 | 199.0 MB | ✅ |
| `prcp_sim_rhythm` | 876 | 85 KB | ✅ |
| `prcp_sim_run` | 38 | 8 KB | ✅ |
| `prcp_sim_scheme` | 5 | 2 KB | ✅ |
| `prcp_sim_term_ratio` | 243 | 25 KB | ✅ |

**模型 (model)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `prcp_model_param` | 37 | 8 KB | ✅ |
| `prcp_model_train` | 0 | 1 KB | ✅ |
| `prcp_model_train_log` | 0 | 1 KB | ✅ |
| `prcp_model_train_result` | 0 | 1 KB | ✅ |
| `prcp_model_version` | 4 | 1 KB | ✅ |

**系统 (sys)**

| 表名 | 行数 | 文件大小 | 还原校验 |
|---|---:|---:|:---:|
| `sys_dict` | 113 | 17 KB | ✅ |
| `sys_dict_item` | 5 | 1 KB | ✅ |
| `sys_login_log` | 2 | 1 KB | ✅ |
| `sys_op_log` | 1 | 1 KB | ✅ |
| `sys_role` | 1 | 1 KB | ✅ |
| `sys_user` | 2 | 1 KB | ✅ |
| `sys_user_role` | 1 | 1 KB | ✅ |

## 使用方法

### 1. 先建表（必需）

数据脚本**不含建表语句**，需配合结构脚本执行：

```bash
mysql -u<user> -p prcp_db < ../prcp_full/01_prcp_full_schema.sql
```

### 2. 导入数据

**方式 A — 整包导入（推荐，需先建表）**

```bash
# 解压
tar -xzf prcp_data_export.tar.gz

# 逐表导入（可并行，注意外键顺序）
for f in data/*.sql; do
  echo "导入 $f"
  mysql -u<user> -p prcp_db < "$f"
done
```

**方式 B — 用 mysql 客户端 source（推荐，已验证）**

```bash
for f in data/*.sql; do
  mysql -u<user> -p prcp_db -e "source $f"
done
```

> ⚠️ 注意：`< file` 重定向会与 `sudo -S` 的密码管道冲突（重定向优先，密码管道丢失）。
> 带 sudo 时请改用 `-e "source file"` 形式。

### 3. 校验

```bash
# 逐表行数比对（与生产库对比）
mysql -u<user> -p -N -B -e "
SELECT 'prcp_coa_node', COUNT(*) FROM prcp_db.prcp_coa_node
UNION ALL SELECT 'prcp_sim_result', COUNT(*) FROM prcp_db.prcp_sim_result;
"
```

## 导入注意事项

1. **外键顺序**：`prcp_full` 结构脚本中含 4 个外键约束。若目标库已建好带外键的表，
   建议先 `SET FOREIGN_KEY_CHECKS=0`（各文件头部已包含该语句），再按字母序导入；
   若报外键冲突，改为先导入被引用表。
2. **`sys_user` 表含密码哈希**，导入到非生产环境前建议清空或改密。
3. **`prcp_sim_result` 单文件 208 MB**，导入耗时最长（约 40 秒），建议单独执行。
4. **大数据表可按需排除**：`prcp_sim_result`（119,643 行）、`prcp_esg_curve_point`（76,072 行）
   是历史模拟结果与情景曲线，若只关心配置类数据可跳过这两张。
5. **`is_deleted=1` 的软删数据也一并导出**，保持与生产库完全一致。

## 校验结论

导出文件已在**临时库实跑还原验证**：

1. 新建临时库 `prcp_data_restore_test`，执行 `prcp_full/01_prcp_full_schema.sql` 建 66 张表
2. 逐个导入 66 个数据文件 → **66/66 全部成功，0 失败**
3. 逐表 `COUNT(*)` 比对生产库 vs 还原库 → **66/66 全部 MATCH，0 差异**
4. 压缩包 MD5 校验通过

| 校验项 | 结果 |
|---|---|
| 文件导入成功率 | 66 / 66 (100%) |
| 逐表行数一致性 | 66 / 66 MATCH (100%) |
| 总行数 | 231,184 行全部还原 |
| 换行符纯净度 | 全部纯 LF（CR = 0） |
| 压缩包 MD5 | 一致 |

## 与其他导出脚本的关系

| 目录 | 内容 | 用途 |
|---|---|---|
| `../prcp_full/` | 66 表 DDL + 存储过程 | 建表结构 |
| `../metric_export/` | 11 张指标表结构 + 数据 | 指标模块专项 |
| `./data/` | **全库 66 表全量数据** | 数据备份 / 环境初始化 |

---

生成时间：2026-12-22 · 数据源：生产库 `prcp_db`
