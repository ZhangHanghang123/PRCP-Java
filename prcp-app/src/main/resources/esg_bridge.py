#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""PRCP Java 版 ESG 场景工厂 · Python 桥接脚本

Java 后端不实现 HJM / PCA / .pt 解析, 全部委托本脚本执行 citideepalm 的
生成与解析能力, 保证与 Python 版 (PRCP/backend/app/services/esg_bridge.py)
口径完全一致。

用法 (子命令):
  export-csv   --source --start --end --out <csv>
                从 prcp_esg_curve_point 导出引擎输入 CSV
                (CNYBOND 取 SPOT 点值; 其余 source 由 Svensson 参数还原)

  generate     --csv <path> --scenarios --seed --out <dir> [--initial-date]
                [--horizon-months N]
                调 citideepalm esg/scripts/generate_prcp_training_scenarios.py
                生成 market .pt, 返回 manifest + 探针结果
                --horizon-months N  月步数 (0=引擎默认 36); 引擎只从 config 读,
                非默认值会写临时 config 并用 --config 传入

  probe        --pt <path>
                解析 market .pt → JSON (shape / metadata / 抽检指标 / PCA)

  analyze      --pt <path> [--curve-limit --month --scenario --tenors]
                利率情景四视图分析 (曲线族 / 分位数带 / 期限结构 / 因子序列)

  export       --pt <path> --out-dir <dir> [--package-code --scenarios --months]
                情景包导出 → scenarios.csv (长表明细) + scenarios.npz (数值包)
                --scenarios N 只导前 N 个情景 (0=全部); --months 0,6,12 只导指定月份

所有子命令统一输出 JSON 到 stdout (单行), 错误以 {"error": "..."} 形式输出。
执行时需用 citideepalm 的 venv python (含 torch / numpy / pandas)。
"""
import argparse
import csv
import json
import os
import subprocess
import sys
import time
from pathlib import Path

# ============================================================
# 配置
# ============================================================
REPO = Path(os.environ.get("ESG_REPO", "/opt/citideepalm/repo"))
VENV_PY = os.environ.get("ESG_VENV_PY", "/opt/citideepalm/venv/bin/python")

# Svensson 还原用的期限 (月) —— 对齐 Python 版 QUOTE_TENORS
QUOTE_TENORS = [1, 2, 3, 6, 9, 12, 24, 36, 60, 84, 120, 180, 240, 360, 480, 600]
# 引擎输出网格 (月) —— citideepalm 统一用 360 期
GRID_MONTHS = 360
# 分位数带默认关注的期限
KEY_TENORS = [1, 3, 6, 12, 24, 60, 120, 240, 360]
# PCA 因子标签
PCA_FACTOR_LABELS = ["利率水平", "期限斜率", "曲度"]

# CSV 契约: date,tenor_months,spot_percent (百分比, 不除 100)
CSV_HEADER = ["date", "tenor_months", "spot_percent"]


def out(obj):
    """输出单行 JSON"""
    sys.stdout.write(json.dumps(obj, ensure_ascii=False, default=str) + "\n")
    sys.stdout.flush()


def fail(msg, code=1):
    out({"error": str(msg)})
    sys.exit(code)


# ============================================================
# ① export-csv —— 从库导出引擎输入 CSV
# ============================================================
def svensson_pct(theta0, theta1, theta2, theta3, lambda1, lambda2, tenors):
    """Svensson 6 参数 → 指定期限利率(百分比) —— 与 Python 版同公式"""
    import numpy as np
    T = np.asarray(tenors, dtype=float) / 12.0
    l1 = float(max(lambda1 or 1e-9, 1e-9))
    l2 = float(max(lambda2 or 1e-9, 1e-9))
    x1 = np.where(T > 1e-12, T / l1, 1e-12)
    x2 = np.where(T > 1e-12, T / l2, 1e-12)
    e1, e2 = np.exp(-x1), np.exp(-x2)
    H1 = np.where(x1 > 1e-12, (1 - e1) / x1, 1.0)
    H2 = np.where(x2 > 1e-12, (1 - e2) / x2, 1.0)
    return (float(theta0) + float(theta1) * H1
            + float(theta2) * (H1 - e1) + float(theta3) * (H2 - e2))


def cmd_export_csv(a):
    """从 PRCP 库导出 16 期限历史 CSV (Java 侧已查库, 通过 --rows-file 传 JSON)"""
    out_path = Path(a.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    # 数据量可达数万行, 必须走文件传参 (命令行会超 ARG_MAX)
    rows_file = Path(a.rows_file) if a.rows_file else None
    if rows_file and rows_file.exists():
        rows = json.loads(rows_file.read_text(encoding="utf-8"))
    elif a.rows:
        rows = json.loads(a.rows)
    else:
        fail("未提供曲线数据行 (--rows-file)")

    if not rows:
        fail("未提供曲线数据行")

    records = []
    if a.source == "CNYBOND":
        # SPOT 点值口径: rows = [[curve_date, tenor_months, spot_percent], ...]
        for r in rows:
            records.append({"date": str(r[0]), "tenor_months": int(r[1]),
                            "spot_percent": float(r[2])})
    else:
        # Svensson 参数口径: rows = [[curve_date, th0,th1,th2,th3,l1,l2], ...]
        for r in rows:
            pct = svensson_pct(r[1], r[2], r[3], r[4], r[5], r[6], QUOTE_TENORS)
            for t, v in zip(QUOTE_TENORS, pct):
                records.append({"date": str(r[0]), "tenor_months": int(t),
                                "spot_percent": float(v)})

    if len(records) < 30:
        fail(f"曲线数据不足（{len(records)} 行），请检查数据源与日期区间")

    # 按日期+期限排序
    records.sort(key=lambda x: (x["date"], x["tenor_months"]))

    # 完整性校验: 每个日期必须覆盖全部 16 个期限 (引擎 load_history 拒绝缺失)
    by_date = {}
    for r in records:
        by_date.setdefault(r["date"], set()).add(r["tenor_months"])
    need = set(QUOTE_TENORS)
    bad = [d for d, ts in by_date.items() if ts != need]
    if bad:
        # 丢弃不完整日期, 而不是让引擎报「incomplete observations」
        bad_set = set(bad)
        records = [r for r in records if r["date"] not in bad_set]
        by_date = {d: ts for d, ts in by_date.items() if d not in bad_set}
        if len(by_date) < 3:
            fail(f"完整日期不足 3 个（共 {len(by_date)} 个），无法标定")

    with out_path.open("w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(CSV_HEADER)
        for r in records:
            w.writerow([r["date"], r["tenor_months"], f"{r['spot_percent']:.10g}"])

    out({"ok": True, "csv_path": str(out_path), "rows": len(records),
         "dates": len(by_date), "tenors": len(QUOTE_TENORS),
         "sha256": sha256_file(out_path)})


def sha256_file(p):
    import hashlib
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


# ============================================================
# ② generate —— 调 citideepalm 生成 market .pt
# ============================================================
def cmd_generate(a):
    csv_path = Path(a.csv)
    if not csv_path.exists():
        fail(f"CSV 不存在: {csv_path}")
    out_dir = Path(a.out)
    out_dir.mkdir(parents=True, exist_ok=True)

    script = REPO / "esg/scripts/generate_prcp_training_scenarios.py"
    if not script.exists():
        fail(f"citideepalm 生成脚本不存在: {script}")

    cmd = [VENV_PY, str(script),
           "--market-history", str(csv_path),
           "--scenario-count", str(a.scenarios),
           "--seed", str(a.seed),
           "--output", str(out_dir)]
    if a.initial_date:
        cmd += ["--initial-date", a.initial_date]

    # 月步数 (horizon_months): 引擎从 config 读, 非默认值需写临时 config 再用 --config 传入
    # —— 引擎脚本的 --config 是唯一能改 horizon 的入口 (命令行没有 --horizon-months)
    horizon_used = None
    if a.horizon_months:
        base_cfg = REPO / "esg" / "config" / "scenarios.json"
        if not base_cfg.exists():
            fail(f"引擎默认 config 不存在: {base_cfg}")
        cfg = json.loads(base_cfg.read_text(encoding="utf-8"))
        horizon_used = int(a.horizon_months)
        cfg["horizon_months"] = horizon_used
        cfg["scenario_count"] = int(a.scenarios)
        cfg["seed"] = int(a.seed)
        if a.initial_date:
            cfg["initial_date"] = a.initial_date
        tmp_cfg = out_dir / "scenarios_config.json"
        tmp_cfg.write_text(json.dumps(cfg, ensure_ascii=False, indent=2), encoding="utf-8")
        cmd += ["--config", str(tmp_cfg)]

    t0 = time.time()
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True,
                              timeout=a.timeout, cwd=str(REPO / "esg"))
    except subprocess.TimeoutExpired:
        fail(f"生成超时（>{a.timeout}s）")
    dur = int((time.time() - t0) * 1000)
    if proc.returncode != 0:
        fail("citideepalm 生成失败: " + (proc.stderr[-800:] or proc.stdout[-800:]))

    manifest_path = out_dir / "manifest.json"
    manifest = {}
    if manifest_path.exists():
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    pt_path = Path(manifest.get("scenario_file", ""))
    if not pt_path.exists():
        pts = sorted(out_dir.glob("hjm_*.pt"))
        if not pts:
            fail(f"未找到 market .pt 输出：{out_dir}")
        pt_path = pts[0]

    # 顺带探针解析, 一次 subprocess 拿全部指标
    info = probe_pt(pt_path)

    out({"ok": True, "pt_path": str(pt_path), "output_dir": str(out_dir),
         "manifest": manifest, "duration_ms": dur,
         "horizon_months": horizon_used if horizon_used is not None
         else manifest.get("horizon_months"),
         "cmd": " ".join(cmd), "info": info})


# ============================================================
# ③ probe —— 解析 market .pt
# ============================================================
def probe_pt(pt_path):
    """解析 market .pt → dict (metadata / 抽检指标 / PCA 因子)"""
    import numpy as np
    import torch
    pack = torch.load(str(pt_path), map_location="cpu", weights_only=False)
    metadata = pack.get("metadata", {}) if isinstance(pack, dict) else {}
    yields = pack.get("yields") if isinstance(pack, dict) else pack
    if not isinstance(yields, torch.Tensor) or yields.ndim != 3:
        fail("yields must be 3d tensor")
    arr = yields.numpy()
    n_sc, n_t, n_m = arr.shape
    final = arr[:, -1, :]
    i1, i30 = min(1, n_m - 1), min(360, n_m) - 1
    jsonable = {k: v for k, v in metadata.items()
                if isinstance(v, (str, int, float, bool, list, type(None)))}
    res = {
        "shape": [int(n_sc), int(n_t), int(n_m)],
        "metadata": jsonable,
        "y1m_mean": float(final[:, i1].mean()),
        "y30y_mean": float(final[:, i30].mean()),
        "y1m_p10": float(np.percentile(final[:, i1], 10)),
        "y1m_p50": float(np.percentile(final[:, i1], 50)),
        "y1m_p90": float(np.percentile(final[:, i1], 90)),
        "file_bytes": os.path.getsize(str(pt_path)),
    }
    esg = pack.get("esg", {}) if isinstance(pack, dict) else {}
    pca = esg.get("policy_pca") if isinstance(esg, dict) else None
    if pca is not None:
        comp = np.asarray(pca["components_"], dtype="float64")
        mean = np.asarray(pca["mean_"], dtype="float64").ravel()
        evr = np.asarray(pca.get("_explained_variance_ratio_",
                                 pca.get("_explained_variance_ratio", [])),
                         dtype="float64").ravel()
        res["pca"] = {
            "components": comp.round(10).tolist(),
            "mean": mean.round(10).tolist(),
            "explained_variance_ratio": evr.round(10).tolist(),
            "n_factors": int(comp.shape[0]),
            "n_tenors": int(comp.shape[1]),
        }
    fac = esg.get("factors") if isinstance(esg, dict) else None
    if fac is not None:
        f = np.asarray(fac, dtype="float64")
        res["factor_shape"] = [int(x) for x in f.shape]
        res["factor_stats"] = {"min": float(f.min()), "max": float(f.max()),
                               "mean": float(f.mean()), "std": float(f.std())}
    return res


def cmd_probe(a):
    pt = Path(a.pt)
    if not pt.exists():
        fail(f".pt 不存在: {pt}")
    out({"ok": True, "info": probe_pt(pt)})


# ============================================================
# ④ analyze —— 利率情景四视图
# ============================================================
def cmd_analyze(a):
    import numpy as np
    import torch
    pt = Path(a.pt)
    if not pt.exists():
        fail(f".pt 不存在: {pt}")
    pack = torch.load(str(pt), map_location="cpu", weights_only=False)
    yields = pack.get("yields") if isinstance(pack, dict) else pack
    arr = yields.numpy()
    esg = pack.get("esg", {}) if isinstance(pack, dict) else {}
    factors = esg.get("factors") if isinstance(esg, dict) else None
    n_sc, n_t, n_ten = arr.shape

    month = max(0, min(int(a.month), n_t - 1))
    scenario = max(0, min(int(a.scenario), n_sc - 1))
    curve_limit = max(1, min(int(a.curve_limit), n_sc))

    # 曲线族: 指定月份的前 N 条情景曲线
    slice_month = arr[:, month, :]
    fam_idx = list(range(min(curve_limit, n_sc)))
    curve_family = {
        "month": month,
        "scenario_ids": fam_idx,
        "tenors": list(range(1, n_ten + 1)),
        "curves": [[round(float(v), 6) for v in slice_month[i]] for i in fam_idx],
    }

    # 分位数带: 选定期限在各月份上的 P10/P50/P90
    qt = [int(t) for t in (a.quantile_tenors or KEY_TENORS) if 1 <= int(t) <= n_ten]
    band = {"months": list(range(n_t)), "series": {}}
    for t in qt:
        col = arr[:, :, t - 1]
        band["series"][str(t)] = {
            "p10": [round(float(v), 6) for v in np.percentile(col, 10, axis=0)],
            "p50": [round(float(v), 6) for v in np.percentile(col, 50, axis=0)],
            "p90": [round(float(v), 6) for v in np.percentile(col, 90, axis=0)],
        }

    # 期限结构: 指定情景在代表月份的整条曲线
    ts_months = sorted({0, min(6, n_t - 1), min(12, n_t - 1),
                        min(24, n_t - 1), n_t - 1})
    term_structure = {
        "scenario": scenario,
        "months": ts_months,
        "tenors": list(range(1, n_ten + 1)),
        "curves": {str(m): [round(float(v), 6) for v in arr[scenario, m, :]]
                   for m in ts_months},
    }

    # 因子时间序列: 指定情景的 3 因子
    factor_series = None
    if factors is not None and np.asarray(factors).ndim == 3:
        f = np.asarray(factors, dtype="float64")
        factor_series = {
            "scenario": scenario,
            "months": list(range(f.shape[1])),
            "names": [f"F{i+1}" for i in range(f.shape[2])],
            "values": [[round(float(v), 8) for v in f[scenario, :, k]]
                       for k in range(f.shape[2])],
        }

    out({"ok": True, "n_scenarios": int(n_sc), "n_months": int(n_t),
         "n_tenors": int(n_ten), "month": month, "scenario": scenario,
         "curve_limit": curve_limit, "curve_family": curve_family,
         "quantile_band": band, "term_structure": term_structure,
         "factor_series": factor_series})


# ============================================================
# ⑤ export —— 情景包导出 (CSV 明细 / NPZ 数值包)
# ============================================================
def cmd_export(a):
    """把 market .pt 导出为业务可用的 CSV 明细与 NPZ 数值包

    CSV 契约: scenario,month,tenor_months,spot_percent,quote_convention
    NPZ 键: yields(情景×月×期限) / factors / scenario_ids / months /
            tenors_months / package_code / quote_convention
    """
    import numpy as np
    import torch
    pt = Path(a.pt)
    if not pt.exists():
        fail(f".pt 不存在: {pt}")
    outdir = Path(a.out_dir)
    outdir.mkdir(parents=True, exist_ok=True)

    pack = torch.load(str(pt), map_location="cpu", weights_only=False)
    yields = pack.get("yields") if isinstance(pack, dict) else pack
    arr = yields.numpy()                      # (n_scenarios, n_months, n_tenors)
    esg = pack.get("esg", {}) if isinstance(pack, dict) else {}
    factors = esg.get("factors") if isinstance(pack, dict) else None
    n_sc, n_months, n_ten = arr.shape

    # 可选: 只导前 N 个情景 (全量 CSV 可达数万行, 业务侧常只要单/少���情景)
    limit = int(a.scenarios or 0)
    sc_idx = list(range(n_sc)) if limit <= 0 else list(range(min(limit, n_sc)))

    # 可选: 只导指定月份 (月份索引, 逗号分隔; 默认全部)
    if a.months:
        want = set()
        for tok in str(a.months).split(","):
            tok = tok.strip()
            if tok:
                want.add(max(0, min(int(tok), n_months - 1)))
        mo_idx = sorted(want)
    else:
        mo_idx = list(range(n_months))

    quote = a.quote or "UNCONFIRMED: quote percent / 100 treated as continuous spot"

    # ---- CSV: 长表明细 ----
    # ⚠️ 单位对齐: .pt 里的 yields 是小数口径 (metadata.units=annual_decimal_yield),
    #    而引擎输入 CSV 契约是 spot_percent=百分比(不除 100)。导出统一 ×100 转百分数,
    #    与曲线库 spot_percent 口径一致, 便于业务人员直接与页面收益率对比。
    #
    # ⚠️ 体积: quote_convention 是**包级**元数据, 在 66 万行里逐行重复会占掉 ~77% 体积
    #    (69 字符 × 666000 行 ≈ 46MB)。改为写到首行注释, 列只留 4 个必需字段 → 约 12MB。
    #    pandas 读取用 pd.read_csv(path, comment='#') 跳过注释行。
    csv_path = outdir / (a.csv_name or "scenarios.csv")
    with open(csv_path, "w", newline="", encoding="utf-8-sig") as f:
        f.write(f"# package_code={a.package_code or ''}; units=percent(spot_percent 为百分数); "
                f"shape=scenarios x months x tenors; quote_convention={quote}\n")
        w = csv.writer(f)
        w.writerow(["scenario", "month", "tenor_months", "spot_percent"])
        for si in sc_idx:
            for mi in mo_idx:
                row = arr[si, mi, :]
                for ti in range(n_ten):
                    w.writerow([si, mi, ti + 1, round(float(row[ti]) * 100.0, 6)])

    # ---- NPZ: 完整数值包 ----
    # yields 保持引擎原值 (小数口径), 另存 units 说明
    npz_path = outdir / (a.npz_name or "scenarios.npz")
    fac = (np.asarray(factors, dtype=np.float32) if factors is not None
           else np.zeros((0, 0, 0), dtype=np.float32))
    np.savez_compressed(
        str(npz_path),
        yields=arr.astype(np.float32),
        yields_percent=(arr * 100.0).astype(np.float32),
        factors=fac,
        scenario_ids=np.array(sc_idx, dtype=np.int32),
        months=np.array(mo_idx, dtype=np.int32),
        tenors_months=np.arange(1, n_ten + 1, dtype=np.int32),
        package_code=np.array([a.package_code or ""]),
        quote_convention=np.array([quote]),
        units=np.array(["annual_decimal_yield"]),
    )
    out({"ok": True,
         "csv": str(csv_path), "npz": str(npz_path),
         "csv_bytes": csv_path.stat().st_size, "npz_bytes": npz_path.stat().st_size,
         "n_scenarios": len(sc_idx), "n_months": len(mo_idx), "n_tenors": n_ten,
         "total_scenarios": n_sc, "total_months": n_months,
         "csv_rows": len(sc_idx) * len(mo_idx) * n_ten})


# ============================================================
def main():
    ap = argparse.ArgumentParser(description="PRCP ESG 场景工厂 · Python 桥接")
    sub = ap.add_subparsers(dest="cmd", required=True)

    p = sub.add_parser("export-csv", help="导出引擎输入 CSV")
    p.add_argument("--source", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--rows-file", default="", help="JSON 数组文件: CNYBOND 用 [date,tenor,spot]; 其他用 [date,th0..l2]")
    p.add_argument("--rows", default="", help="JSON 数组 (数据量大时请用 --rows-file)")
    p.set_defaults(func=cmd_export_csv)

    p = sub.add_parser("generate", help="调 citideepalm 生成 market .pt")
    p.add_argument("--csv", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--scenarios", type=int, default=50)
    p.add_argument("--seed", type=int, default=42)
    p.add_argument("--initial-date", default="")
    p.add_argument("--horizon-months", type=int, default=0,
                   help="月步数 (0=用引擎 config 默认值 36); 非默认需写临时 config")
    p.add_argument("--timeout", type=int, default=600)
    p.set_defaults(func=cmd_generate)

    p = sub.add_parser("probe", help="解析 market .pt")
    p.add_argument("--pt", required=True)
    p.set_defaults(func=cmd_probe)

    p = sub.add_parser("analyze", help="利率情景四视图分析")
    p.add_argument("--pt", required=True)
    p.add_argument("--curve-limit", type=int, default=10)
    p.add_argument("--month", type=int, default=0)
    p.add_argument("--scenario", type=int, default=0)
    p.add_argument("--quantile-tenors", default="")
    p.set_defaults(func=cmd_analyze)

    p = sub.add_parser("export", help="情景包导出 (CSV 明细 / NPZ 数值包)")
    p.add_argument("--pt", required=True)
    p.add_argument("--out-dir", required=True)
    p.add_argument("--package-code", default="")
    p.add_argument("--scenarios", type=int, default=0, help="只导前 N 个情景, 0=全部")
    p.add_argument("--months", default="", help="只导指定月份索引(逗号分隔), 空=全部")
    p.add_argument("--csv-name", default="scenarios.csv")
    p.add_argument("--npz-name", default="scenarios.npz")
    p.add_argument("--quote", default="")
    p.set_defaults(func=cmd_export)

    a = ap.parse_args()
    try:
        a.func(a)
    except SystemExit:
        raise
    except Exception as exc:  # noqa: BLE001
        import traceback
        fail(f"{type(exc).__name__}: {exc}")


if __name__ == "__main__":
    main()
