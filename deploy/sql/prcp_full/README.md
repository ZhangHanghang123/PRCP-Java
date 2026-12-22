# PRCP 模块 — 全量建表语句

生产库 `prcp_db` 的完整 DDL 导出，可直接用于新环境初始化 / 结构比对。

## 文件

| 文件 | 内容 | 大小 |
|---|---|---|
| `01_prcp_full_schema.sql` | 全部 66 张表的 `CREATE TABLE`（含索引、外键、注释、字符集） | ~122 KB |
| `02_prcp_routines.sql` | 存储过程 `prcp_generate_24m_forecast` | ~2.4 KB |

## 来源

- 生成日期：2026-12-22
- 生产库：`43.143.253.186` / `prcp_db`（MySQL 8.0.46）
- 导出方式：`mysqldump --no-data --skip-comments --skip-add-drop-table`

> 旧的 `../prcp_module/01_prcp_schema.sql` 只覆盖 49 张表，且结构已过期
> （如 `prcp_kpi_definition` 缺 `is_scored` / `value_source` / `display_order` 等 9 列），
> **以本目录为准**。

## 表清单（66 张）

| 分组 | 数量 | 表 |
|---|---|---|
| 账户册 `prcp_coa_*` | 2 | `prcp_coa_node`、`prcp_coa_scheme` |
| 基础数据 `prcp_data_*` | 5 | `prcp_data_basic`、`prcp_data_balance`、`prcp_data_reverse`、`prcp_data_maint_value`、`prcp_data_basic_bucket_bak_20261021` |
| 反算 `prcp_reverse_*` | 6 | `prcp_reverse_scheme`、`prcp_reverse_run`、`prcp_reverse_run_log`、`prcp_reverse_run_round`、`prcp_reverse_result`、`prcp_reverse_target` |
| 新业务模拟 `prcp_sim_*` | 7 | `prcp_sim_scheme`、`prcp_sim_node_config`、`prcp_sim_growth_config`、`prcp_sim_rhythm`、`prcp_sim_term_ratio`、`prcp_sim_result`、`prcp_sim_run` |
| 指标 `prcp_kpi_*` | 7 | `prcp_kpi_scheme`、`prcp_kpi_definition`、`prcp_kpi_value`、`prcp_kpi_score_rule`、`prcp_kpi_score_segment`、`prcp_kpi_score_segment_bak_20261022`、`prcp_kpi_calc_rule` |
| 报表 `prcp_rpt_*` | 3 | `prcp_rpt_report`、`prcp_rpt_item`、`prcp_rpt_value` |
| 计量系数 `prcp_metric_*` | 2 | `prcp_metric_item`、`prcp_metric_coefficient` |
| 利率曲线 `prcp_rate_*` | 3 | `prcp_rate_scheme`、`prcp_rate_point`、`prcp_rate_curv` |
| 模型 `prcp_model_*` | 5 | `prcp_model`、`prcp_model_param`、`prcp_model_version`、`prcp_model_train`、`prcp_model_train_log`、`prcp_model_train_result` |
| ESG `prcp_esg_*` | 11 | `prcp_esg_scheme`、`prcp_esg_run`、`prcp_esg_scenario`、`prcp_esg_curve_point`、`prcp_esg_account_config`、`prcp_esg_decision_bucket`、`prcp_esg_bridge_package`、`prcp_esg_bridge_pca`、`prcp_esg_bridge_month`、`prcp_esg_bridge_final`、`prcp_esg_bridge_result` |
| 参数补录 `prcp_*_param` | 8 | `prcp_cet1_param`、`prcp_lcr_param`、`prcp_nsfr_param`、`prcp_nim_param`、`prcp_roe_param`、`prcp_eve_param`、`prcp_operating_cost`、`prcp_data_maint_value` |
| 系统表 `sys_*` | 7 | `sys_user`、`sys_user_role`、`sys_role`、`sys_dict`、`sys_dict_item`、`sys_login_log`、`sys_op_log` |

## 外键约束（4 个）

| 约束名 | 从 | 到 |
|---|---|---|
| `fk_sim_cfg_node` | `prcp_sim_growth_config.coa_node_id` | `prcp_coa_node.id` |
| `fk_sim_cfg_scheme` | `prcp_sim_growth_config.scheme_id` | `prcp_sim_scheme.id` |
| `fk_sim_scheme_coa` | `prcp_sim_scheme.coa_scheme_id` | `prcp_coa_scheme.id` |
| `fk_sim_ratio_cfg` | `prcp_sim_term_ratio.config_id` | `prcp_sim_node_config.id` |

## 执行方式

```bash
# ⚠️ 会清空目标库同名表
mysql --user=prcp --password=*** prcp_db < 01_prcp_full_schema.sql

# 存储过程（需 DELIMITER 支持，mysql 客户端原生支持）
mysql --user=prcp --password=*** prcp_db < 02_prcp_routines.sql
```

## 备份原库（执行前必做）

```bash
mysqldump --user=prcp --password=*** --no-tablespaces prcp_db > prcp_backup_$(date +%Y%m%d).sql
```

## 相关目录

- `../metric_export/` —— 指标相关 11 张表的结构 + 数据脚本
- `../prcp_module/` —— 旧版 schema 脚本（结构已过期，仅供历史参考）
