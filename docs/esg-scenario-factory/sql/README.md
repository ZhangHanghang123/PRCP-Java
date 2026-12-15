# ESG 场景工厂 · SQL 脚本

从生产库 `prcp_db` mysqldump 直接导出，与线上结构完全一致（2026-12-15）。

| # | 文件 | 大小 | 内容 |
|---|---|---|---|
| 1 | `01_schema.sql` | 7.3 KB | 5 张表 CREATE TABLE |
| 2 | `02_data_business.sql` | 72 KB | 方案 / 情景包 / PCA / 运行历史 |
| 3 | `03_data_curve_point_full.sql` | 25 MB | 曲线点值全量 75,459 行 |
| 4 | `04_data_curve_point_recent.sql` | 1.4 MB | 曲线点值 2025-01-01 起（轻量版） |

## 执行顺序

```bash
mysql -u<user> -p <db> < sql/01_schema.sql
mysql -u<user> -p <db> < sql/02_data_business.sql
# 曲线点值二选一
mysql -u<user> -p <db> < sql/04_data_curve_point_recent.sql   # 轻量（演示/测试推荐）
# 或
mysql -u<user> -p <db> < sql/03_data_curve_point_full.sql    # 全量
```

## ⚠️ 导入 02 后必须同步搬运 .pt 文件

`prcp_esg_bridge_package.market_pt_path` 指向服务器绝对路径：

```
/opt/citideepalm/work/prcp-java/gen_afc643cf/hjm_5f_24m_50.pt
```

只导 SQL 不搬文件 → 结果分析的图②③④ 与情景下载功能不可用。
目标环境的 `ESG_WORK_DIR` 路径需与库中记录一致，否则需同步 UPDATE 该字段。

## 说明

- 导出前已将情景包从 15 个清理为 1 个（保留 `BRG_74319e1650c1`：50 情景 × 24 月 × 360 期限，
  seed 20261012），PCA 8,006 → 540 行，磁盘工作目录 78 MB → 2.1 MB。
- 清理前全量备份：`/home/almd/prcp_backup/esg_before_pack_cleanup_20261215_085944.sql`（26 MB）
- 本目录**不含** 6 张 PRCPALM 遗留表（account_config / bridge_final / bridge_month /
  bridge_result / decision_bucket / scenario）—— Java 版场景工厂不引用它们。

详细口径与业务流程见上级目录 `ESG场景工厂_需求与设计说明书.html`。
