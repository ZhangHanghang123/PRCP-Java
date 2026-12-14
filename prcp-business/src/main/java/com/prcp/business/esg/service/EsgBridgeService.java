package com.prcp.business.esg.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.prcp.common.exception.BizException;
import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * <p>ESG 场景工厂 · 桥接服务 (对位 Python 版 {@code services/esg_bridge.py})</p>
 *
 * <p><b>架构要点</b>: Java 版<b>不再自研 HJM</b>。所有 Python 侧计算
 * (CSV 导出 / HJM 生成 / .pt 解析 / 情景四视图) 统一委托 {@code esg_bridge.py}
 * 执行, 本类只负责: 查库 → 调桥接脚本 → 落库 → 出参。
 * 口径与 Python 版 100% 一致, 避免两套实现漂移。</p>
 *
 * <p><b>四步流程与主表</b>:</p>
 * <ol>
 *   <li>方案定义 — {@code prcp_esg_scheme} (EsgSchemeController 复用)</li>
 *   <li>曲线准备 — {@code prcp_esg_curve_point} (EsgCurveController 复用)</li>
 *   <li>情景生成 — {@code prcp_esg_bridge_package} + {@code prcp_esg_bridge_pca}</li>
 *   <li>结果分析 — package + pca + market.pt 实时解析</li>
 * </ol>
 *
 * <p><b>关键约定</b>:</p>
 * <ul>
 *   <li>桥接脚本必须用 citideepalm 的 venv python (含 torch), 不用系统 python3</li>
 *   <li>CSV 契约: {@code date,tenor_months,spot_percent} (百分比, 不除 100);
 *       每个日期必须覆盖全部 16 个期限 (引擎 load_history 拒绝缺失, 不做时间填充)</li>
 *   <li>market .pt 保留文件形态, 但 PCA 因子必须入库 (首屏不实时解析)</li>
 *   <li>落库时校验 metadata 的口径声明 (非生产口径标识不得丢失)</li>
 * </ul>
 *
 * @author zhanghh
 * @since 2026-12-11
 * @see com.prcp.business.esg.controller.EsgBridgeController
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EsgBridgeService {

    private final JdbcTemplate jdbc;
    private final ObjectMapper om = new ObjectMapper();

    /** citideepalm 仓库根目录 */
    @Value("${esg.repo:/opt/citideepalm/repo}")
    private String esgRepo;

    /** citideepalm venv 的 python (含 torch) */
    @Value("${esg.venv-python:/opt/citideepalm/venv/bin/python}")
    private String venvPython;

    /** 桥接脚本落地路径 */
    @Value("${esg.bridge-script:/opt/citideepalm/prcp_esg_bridge.py}")
    private String bridgeScript;

    /** 工作目录 (CSV / .pt 中间产物) */
    @Value("${esg.work-dir:/opt/citideepalm/work/prcp-java}")
    private String workDir;

    /** 引擎生成超时 (秒) */
    @Value("${esg.generate-timeout-sec:600}")
    private int generateTimeoutSec;

    /** 曲线查询口径 (仅 CNYBOND SPOT 点值) */
    private static final List<Integer> QUOTE_TENORS =
            List.of(1, 2, 3, 6, 9, 12, 24, 36, 60, 84, 120, 180, 240, 360, 480, 600);

    /** PCA 因子标签 */
    private static final List<String> PCA_FACTOR_LABELS =
            List.of("利率水平", "期限斜率", "曲度");

    // ============================================================
    // ③ 情景生成
    // ============================================================

    /**
     * <p>生成情景包 — 对位 Python 版 {@code POST /esg-bridge/generate}</p>
     *
     * <p>流程: 查库导出 CSV → 调 citideepalm 生成 market.pt → 探针解析
     * → 落库 prcp_esg_bridge_package → 落库 PCA 因子 → 预热情景缓存。</p>
     *
     * @param schemeId 方案 ID (可空, 留痕用)
     * @param body     {source, start_date, end_date, n_scenarios, seed, initial_date}
     * @return R.ok({package_id, package_code, ...})
     */
    public R<Map<String, Object>> generate(Long schemeId, Map<String, Object> body) {
        String source = str(body.get("source"));
        if (source == null || source.isEmpty()) source = "CNYBOND";
        String startDate = str(body.get("start_date"));
        String endDate = str(body.get("end_date"));
        int nScenarios = body.get("n_scenarios") == null ? 50
                : ((Number) body.get("n_scenarios")).intValue();
        int seed = body.get("seed") == null ? 42 : ((Number) body.get("seed")).intValue();
        String initialDate = str(body.get("initial_date"));
        Integer horizonMonths = body.get("horizon_months") == null ? null
                : ((Number) body.get("horizon_months")).intValue();

        // 套用方案: 请求未显式给定的参数, 从方案带出 (让方案参数真正生效)
        // —— 优先级: 请求体 > 方案字段
        if (schemeId != null) {
            Map<String, Object> sc = loadSchemeDefaults(schemeId);
            if (sc != null) {
                if (startDate == null || startDate.isEmpty())
                    startDate = str(sc.get("startDate"));
                if (endDate == null || endDate.isEmpty())
                    endDate = str(sc.get("endDate"));
                if (body.get("n_scenarios") == null && sc.get("nScenarios") != null)
                    nScenarios = ((Number) sc.get("nScenarios")).intValue();
                if (body.get("seed") == null && sc.get("seed") != null)
                    seed = ((Number) sc.get("seed")).intValue();
                if (horizonMonths == null && sc.get("nSteps") != null)
                    horizonMonths = ((Number) sc.get("nSteps")).intValue();
            }
        }

        try {
            Files.createDirectories(Paths.get(workDir));
        } catch (Exception e) {
            throw BizException.badRequest("工作目录创建失败：" + e.getMessage());
        }

        // ① 查库取曲线 → 交给桥接脚本导出 CSV
        List<Object> rows = queryCurveRows(source, startDate, endDate);
        if (rows.isEmpty()) {
            throw BizException.badRequest(String.format(
                    "曲线数据不足：source=%s, %s ~ %s。请先在「曲线准备」步骤灌入数据。",
                    source, startDate, endDate));
        }

        String stamp = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Path csvPath = Paths.get(workDir, "history_" + source + "_" + stamp + ".csv");

        // 数据量可达数万行, 必须走临时文件传参 (命令行会超 ARG_MAX)
        Path rowsPath = Paths.get(workDir, "rows_" + source + "_" + stamp + ".json");
        try {
            Files.write(rowsPath, toJson(rows).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw BizException.badRequest("曲线数据写临时文件失败：" + e.getMessage());
        }

        Map<String, Object> csvRes = runBridge(new String[]{
                "export-csv",
                "--source", source,
                "--out", csvPath.toString(),
                "--rows-file", rowsPath.toString()});
        if (csvRes.get("error") != null) {
            throw BizException.badRequest("CSV 导出失败：" + csvRes.get("error"));
        }

        // ② 调 citideepalm 生成 market.pt
        Path genDir = Paths.get(workDir, "gen_" + stamp);
        List<String> genArgs = new ArrayList<>(List.of(
                "generate",
                "--csv", csvPath.toString(),
                "--out", genDir.toString(),
                "--scenarios", String.valueOf(nScenarios),
                "--seed", String.valueOf(seed),
                "--timeout", String.valueOf(generateTimeoutSec)));
        if (initialDate != null && !initialDate.isEmpty()) {
            genArgs.add("--initial-date");
            genArgs.add(initialDate);
        }
        if (horizonMonths != null && horizonMonths > 0) {
            genArgs.add("--horizon-months");
            genArgs.add(String.valueOf(horizonMonths));
        }
        Map<String, Object> genRes = runBridge(genArgs.toArray(new String[0]));
        if (genRes.get("error") != null) {
            throw BizException.badRequest("情景生成失败：" + genRes.get("error"));
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> info = (Map<String, Object>) genRes.get("info");
        if (info == null) throw BizException.badRequest("生成结果缺少 info");
        @SuppressWarnings("unchecked")
        Map<String, Object> metadata = (Map<String, Object>) info.get("metadata");
        if (metadata == null) metadata = new HashMap<>();

        String ptPath = str(genRes.get("pt_path"));
        long durationMs = genRes.get("duration_ms") == null ? 0L
                : ((Number) genRes.get("duration_ms")).longValue();

        // ③ 落库 prcp_esg_bridge_package
        String pkgCode = "BRG_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        @SuppressWarnings("unchecked")
        List<Object> shape = (List<Object>) info.get("shape");
        int nSc = shape != null && shape.size() > 0 ? ((Number) shape.get(0)).intValue() : 0;
        int nT = shape != null && shape.size() > 1 ? ((Number) shape.get(1)).intValue() : 0;
        int nM = shape != null && shape.size() > 2 ? ((Number) shape.get(2)).intValue() : 0;

        jdbc.update("INSERT INTO prcp_esg_bridge_package"
                        + " (package_code, scheme_id, source_csv_path, market_pt_path, generator, currency, units,"
                        + "  horizon_months, n_scenarios, n_factors, seed, tenor_count, paths_shape_json,"
                        + "  metadata_json, y1m_mean, y30y_mean, y1m_p10, y1m_p50, y1m_p90, file_bytes,"
                        + "  status, duration_ms, created_by)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                pkgCode, schemeId, csvPath.toString(), ptPath,
                str(metadata.get("generator")),
                metadata.get("currency") == null ? "CNY" : str(metadata.get("currency")),
                str(metadata.get("units")),
                metadata.get("horizon_months") == null ? nT - 1
                        : ((Number) metadata.get("horizon_months")).intValue(),
                metadata.get("scenarios") == null ? nSc
                        : ((Number) metadata.get("scenarios")).intValue(),
                metadata.get("factors") == null ? null
                        : ((Number) metadata.get("factors")).intValue(),
                metadata.get("seed") == null ? seed
                        : ((Number) metadata.get("seed")).intValue(),
                nM,
                toJson(shape),
                toJson(metadata),
                info.get("y1m_mean"), info.get("y30y_mean"),
                info.get("y1m_p10"), info.get("y1m_p50"), info.get("y1m_p90"),
                info.get("file_bytes"),
                "SUCCESS", durationMs, 1L);
        Long packageId = jdbc.queryForObject(
                "SELECT id FROM prcp_esg_bridge_package WHERE package_code = ?", Long.class, pkgCode);
        if (packageId == null) throw BizException.badRequest("情景包落库失败");

        // ④ PCA 因子落库 (失败不阻断主流程)
        int pcaRows = 0;
        try {
            pcaRows = savePcaFactors(packageId, info.get("pca"));
        } catch (Exception e) {
            log.warn("[EsgBridgeService] PCA 因子落库失败（不影响情景包）: {}", e.getMessage());
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("package_id", packageId);
        resp.put("package_code", pkgCode);
        resp.put("market_pt_path", ptPath);
        resp.put("source_csv_path", csvPath.toString());
        resp.put("shape", shape);
        resp.put("duration_ms", durationMs);
        resp.put("pca_rows", pcaRows);
        resp.put("metadata", metadata);
        // 本次实际生效的参数 (可能来自方案带出), 供前端展示与核对
        resp.put("n_scenarios", nScenarios);
        resp.put("seed", seed);
        resp.put("horizon_months", horizonMonths != null && horizonMonths > 0
                ? horizonMonths
                : (metadata.get("horizon_months") == null ? null
                        : ((Number) metadata.get("horizon_months")).intValue()));
        resp.put("start_date", startDate);
        resp.put("end_date", endDate);
        resp.put("scheme_id", schemeId);
        return R.ok(resp);
    }

    /**
     * <p>查曲线数据 (中债即期点值口径)</p>
     *
     * <p>曲线库只保留 CNYBOND 中债国债即期曲线 ({@code curve_type='SPOT'}),
     * 行 = [curve_date, tenor_months, spot_percent]。</p>
     *
     * <p>⚠️ 原实现按数据源分 SVENSSON 参数口径 / SPOT 点值口径两条路径 ——
     * 参数口径已随「只保留 CNYBOND」的数据清理下线。</p>
     *
     * @param source    数据源 (仅 CNYBOND)
     * @param startDate 起始日期 (可空)
     * @param endDate   结束日期 (可空)
     * @return 行列表
     */
    private List<Object> queryCurveRows(String source, String startDate, String endDate) {
        List<Object> rows = new ArrayList<>();
        StringBuilder sql = new StringBuilder();
        List<Object> params = new ArrayList<>();

        sql.append("SELECT curve_date, tenor_months, spot_percent"
                + " FROM prcp_esg_curve_point"
                + " WHERE source = ? AND curve_type = 'SPOT' AND is_deleted = 0");
        params.add(source == null || source.isEmpty() ? "CNYBOND" : source);
        if (startDate != null && !startDate.isEmpty()) {
            sql.append(" AND curve_date >= ?");
            params.add(startDate);
        }
        if (endDate != null && !endDate.isEmpty()) {
            sql.append(" AND curve_date <= ?");
            params.add(endDate);
        }
        sql.append(" ORDER BY curve_date, tenor_months");
        for (Map<String, Object> r : jdbc.queryForList(sql.toString(), params.toArray())) {
            rows.add(List.of(
                    r.get("curve_date") == null ? "" : r.get("curve_date").toString(),
                    r.get("tenor_months") == null ? 0 : ((Number) r.get("tenor_months")).intValue(),
                    r.get("spot_percent") == null ? 0d
                            : Double.parseDouble(r.get("spot_percent").toString())));
        }
        return rows;
    }

    /**
     * <p>PCA 因子落库</p>
     *
     * @param packageId 情景包 ID
     * @param pca       探针返回的 pca 段 {components, mean, explained_variance_ratio}
     * @return 落库行数
     */
    @SuppressWarnings("unchecked")
    private int savePcaFactors(Long packageId, Object pcaObj) {
        if (!(pcaObj instanceof Map)) return 0;
        Map<String, Object> pca = (Map<String, Object>) pcaObj;
        List<Object> comps = (List<Object>) pca.get("components");
        List<Object> mean = (List<Object>) pca.get("mean");
        List<Object> evr = (List<Object>) pca.get("explained_variance_ratio");
        if (comps == null || comps.isEmpty() || mean == null || mean.isEmpty()) return 0;

        List<Object[]> batch = new ArrayList<>();
        for (int fi = 0; fi < comps.size(); fi++) {
            List<Object> comp = (List<Object>) comps.get(fi);
            String label = fi < PCA_FACTOR_LABELS.size() ? PCA_FACTOR_LABELS.get(fi)
                    : "factor " + (fi + 1);
            Double ratio = (evr != null && fi < evr.size())
                    ? Double.parseDouble(evr.get(fi).toString()) : null;
            for (int ti = 0; ti < comp.size(); ti++) {
                Double loading = Double.parseDouble(comp.get(ti).toString());
                Double meanRate = ti < mean.size()
                        ? Double.parseDouble(mean.get(ti).toString()) : null;
                batch.add(new Object[]{packageId, fi + 1, label, ti + 1, loading, meanRate, ratio});
            }
        }
        jdbc.batchUpdate("INSERT INTO prcp_esg_bridge_pca"
                        + " (package_id, factor_index, factor_label, tenor_months, loading,"
                        + "  mean_rate, explained_variance_ratio) VALUES (?,?,?,?,?,?,?)",
                batch);
        return batch.size();
    }

    // ============================================================
    // ③/④ 查询
    // ============================================================

    /**
     * <p>情景包列表</p>
     *
     * @param keyword  关键词 (包编码)
     * @param status   状态
     * @param limit    条数
     * @return R.ok({items, total})
     */
    public R<Map<String, Object>> listPackages(String keyword, String status, Integer limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, package_code AS packageCode, scheme_id AS schemeId,"
              + " source_csv_path AS sourceCsvPath, market_pt_path AS marketPtPath,"
              + " generator, currency, units, horizon_months AS horizonMonths,"
              + " n_scenarios AS nScenarios, n_factors AS nFactors, seed, tenor_count AS tenorCount,"
              + " paths_shape_json AS pathsShapeJson, metadata_json AS metadataJson,"
              + " y1m_mean AS y1mMean, y30y_mean AS y30yMean,"
              + " y1m_p10 AS y1mP10, y1m_p50 AS y1mP50, y1m_p90 AS y1mP90,"
              + " file_bytes AS fileBytes, status, duration_ms AS durationMs,"
              + " created_at AS createdAt"
              + " FROM prcp_esg_bridge_package WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isEmpty()) {
            sql.append(" AND package_code LIKE ?");
            params.add("%" + keyword + "%");
        }
        if (status != null && !status.isEmpty()) {
            sql.append(" AND status = ?");
            params.add(status);
        }
        int lim = limit == null || limit <= 0 ? 50 : Math.min(limit, 200);
        sql.append(" ORDER BY id DESC LIMIT ?");
        params.add(lim);
        List<Map<String, Object>> items = jdbc.queryForList(sql.toString(), params.toArray());
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        resp.put("total", items.size());
        return R.ok(resp);
    }

    /**
     * <p>情景包详情 (含 metadata)</p>
     *
     * @param packageId 情景包 ID
     * @return R.ok(详情)
     */
    public R<Map<String, Object>> packageDetail(Long packageId) {
        List<Map<String, Object>> rs = jdbc.queryForList(
                "SELECT id, package_code AS packageCode, scheme_id AS schemeId,"
              + " source_csv_path AS sourceCsvPath, market_pt_path AS marketPtPath,"
              + " generator, currency, units, horizon_months AS horizonMonths,"
              + " n_scenarios AS nScenarios, n_factors AS nFactors, seed, tenor_count AS tenorCount,"
              + " paths_shape_json AS pathsShapeJson, metadata_json AS metadataJson,"
              + " y1m_mean AS y1mMean, y30y_mean AS y30yMean,"
              + " y1m_p10 AS y1mP10, y1m_p50 AS y1mP50, y1m_p90 AS y1mP90,"
              + " file_bytes AS fileBytes, status, duration_ms AS durationMs,"
              + " created_at AS createdAt"
              + " FROM prcp_esg_bridge_package WHERE id = ?", packageId);
        if (rs.isEmpty()) throw BizException.notFound("情景包不存在");
        Map<String, Object> resp = new LinkedHashMap<>(rs.get(0));
        // metadata_json 解析成对象便于前端展示口径声明
        Object metaJson = resp.get("metadataJson");
        if (metaJson != null) {
            try {
                resp.put("metadata", om.readValue(metaJson.toString(), Map.class));
            } catch (Exception ignore) {
                resp.put("metadata", null);
            }
        }
        return R.ok(resp);
    }

    /**
     * <p>PCA 因子 — 对位 Python 版 {@code GET /esg-bridge/packages/{id}/pca}</p>
     *
     * <p>从 prcp_esg_bridge_pca 读取 (生成时已入库, 首屏无需解析 .pt)。</p>
     *
     * @param packageId 情景包 ID
     * @return R.ok({factors:[{index,label,ratio,loadings}], mean_curve:[...]})
     */
    public R<Map<String, Object>> pcaFactors(Long packageId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT factor_index AS factorIndex, factor_label AS factorLabel,"
              + " tenor_months AS tenorMonths, loading, mean_rate AS meanRate,"
              + " explained_variance_ratio AS explainedVarianceRatio"
              + " FROM prcp_esg_bridge_pca WHERE package_id = ? ORDER BY factor_index, tenor_months",
                packageId);

        Map<Integer, Map<String, Object>> factorMap = new LinkedHashMap<>();
        List<Double> meanCurve = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            int fi = ((Number) r.get("factorIndex")).intValue();
            Map<String, Object> f = factorMap.computeIfAbsent(fi, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("index", fi);
                m.put("label", r.get("factorLabel"));
                m.put("ratio", r.get("explainedVarianceRatio"));
                m.put("loadings", new ArrayList<Double>());
                return m;
            });
            @SuppressWarnings("unchecked")
            List<Double> loadings = (List<Double>) f.get("loadings");
            loadings.add(r.get("loading") == null ? 0d
                    : Double.parseDouble(r.get("loading").toString()));
            int ti = ((Number) r.get("tenorMonths")).intValue();
            while (meanCurve.size() < ti) meanCurve.add(0d);
            if (ti - 1 < meanCurve.size()) {
                meanCurve.set(ti - 1, r.get("meanRate") == null ? 0d
                        : Double.parseDouble(r.get("meanRate").toString()));
            }
        }
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("package_id", packageId);
        resp.put("factors", new ArrayList<>(factorMap.values()));
        resp.put("mean_curve", meanCurve);
        return R.ok(resp);
    }

    /**
     * <p>利率情景四视图分析 — 对位 Python 版 {@code GET /esg-bridge/packages/{id}/scenarios}</p>
     *
     * <p>实时解析 market.pt (大文件但可缓存), 返回:
     * 曲线族 / 分位数带 / 期限结构 / 因子序列。</p>
     *
     * @param packageId  情景包 ID
     * @param curveLimit 曲线族条数 (5/10/20/50)
     * @param month      月份索引
     * @param scenario   情景索引
     * @return R.ok(四视图数据)
     */
    public R<Map<String, Object>> analyzeScenarios(Long packageId, Integer curveLimit,
                                                    Integer month, Integer scenario) {
        String ptPath = jdbc.queryForObject(
                "SELECT market_pt_path FROM prcp_esg_bridge_package WHERE id = ?",
                String.class, packageId);
        if (ptPath == null || ptPath.isEmpty()) throw BizException.notFound("情景包缺少 market.pt 路径");

        Map<String, Object> res = runBridge(new String[]{
                "analyze",
                "--pt", ptPath,
                "--curve-limit", String.valueOf(curveLimit == null ? 10 : curveLimit),
                "--month", String.valueOf(month == null ? 0 : month),
                "--scenario", String.valueOf(scenario == null ? 0 : scenario)});
        if (res.get("error") != null) {
            throw BizException.badRequest("情景解析失败：" + res.get("error"));
        }
        res.put("package_id", packageId);
        return R.ok(res);
    }

    /**
     * <p>读取方案的可执行参数 (供「套用方案」带出)</p>
     *
     * <p>只取真正参与生成的字段: 标定区间 / 情景数 / 随机种子 / 月步数。
     * 不取 n_factors —— 引擎 HJM 因子数硬编码为 5, 方案里改它不生效。</p>
     *
     * @param schemeId 方案 ID
     * @return {startDate, endDate, nScenarios, seed, nSteps} 或 null (方案不存在)
     */
    private Map<String, Object> loadSchemeDefaults(Long schemeId) {
        try {
            return jdbc.queryForMap(
                    "SELECT start_date AS startDate, end_date AS endDate,"
                  + " n_scenarios AS nScenarios, seed, n_steps AS nSteps"
                  + " FROM prcp_esg_scheme WHERE id = ? AND is_deleted = 0",
                    schemeId);
        } catch (Exception e) {
            log.warn("[EsgBridgeService] 方案 {} 参数读取失败, 按无方案处理: {}",
                    schemeId, e.getMessage());
            return null;
        }
    }

    /**
     * <p>情景包导出 —— 生成 CSV 明细 与 NPZ 数值包</p>
     *
     * <p>委托 Python 桥接的 {@code export} 子命令: 读 market .pt → 落两个文件到临时目录。</p>
     *
     * @param packageId    情景包 ID
     * @param scenarioLimit 只导前 N 个情景 (null/0 = 全部)
     * @param months       只导指定月份索引 (逗号分隔, 空 = 全部)
     * @return {csvPath, npzPath, csvBytes, npzBytes, nScenarios, nMonths, nTenors, csvRows, dir}
     */
    public Map<String, Object> exportScenarios(Long packageId, Integer scenarioLimit, String months) {
        Map<String, Object> row;
        try {
            row = jdbc.queryForMap(
                    "SELECT package_code AS packageCode, market_pt_path AS marketPtPath,"
                  + " n_scenarios AS nScenarios FROM prcp_esg_bridge_package WHERE id = ?",
                    packageId);
        } catch (Exception e) {
            throw new BizException(404, "情景包不存在: " + packageId);
        }
        String ptPath = row.get("marketPtPath") == null ? null : row.get("marketPtPath").toString();
        if (ptPath == null || ptPath.isEmpty())
            throw new BizException(400, "情景包缺少 market .pt 路径, 无法导出");
        String pkgCode = row.get("packageCode") == null ? "" : row.get("packageCode").toString();

        Path dir;
        try {
            dir = Files.createTempDirectory("prcp_esg_export_");
        } catch (IOException e) {
            throw new BizException(500, "创建临时目录失败: " + e.getMessage());
        }

        List<String> args = new ArrayList<>(List.of(
                "export",
                "--pt", ptPath,
                "--out-dir", dir.toString(),
                "--package-code", pkgCode));
        if (scenarioLimit != null && scenarioLimit > 0)
            args.addAll(List.of("--scenarios", String.valueOf(scenarioLimit)));
        if (months != null && !months.trim().isEmpty())
            args.addAll(List.of("--months", months.trim()));

        Map<String, Object> res = runBridge(args.toArray(new String[0]));
        if (res.containsKey("error"))
            throw new BizException(500, "导出失败: " + res.get("error"));

        Map<String, Object> out = new LinkedHashMap<>(res);
        out.put("dir", dir.toString());
        out.put("packageCode", pkgCode);
        return out;
    }

    // ============================================================
    // 桥接调用
    // ============================================================

    /**
     * <p>调用 Python 桥接脚本</p>
     *
     * @param sub  子命令与参数
     * @return 解析后的 JSON (失败时含 error 字段)
     */
    private Map<String, Object> runBridge(String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(venvPython);
        cmd.add(bridgeScript);
        cmd.addAll(List.of(args));

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(false);
        Map<String, Object> result = new HashMap<>();
        try {
            Process p = pb.start();
            String stdout;
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                stdout = sb.toString();
            }
            String stderr = "";
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                stderr = sb.toString();
            }
            int code = p.waitFor();
            String json = stdout.trim();
            if (!json.isEmpty()) {
                int nl = json.lastIndexOf('\n');
                String last = nl >= 0 ? json.substring(nl + 1) : json;
                try {
                    result = om.readValue(last, Map.class);
                } catch (Exception e) {
                    result.put("error", "桥接输出解析失败: " + stdout.substring(0,
                            Math.min(300, stdout.length())));
                }
            } else {
                result.put("error", "桥接无输出, exit=" + code + ", stderr="
                        + stderr.substring(0, Math.min(500, stderr.length())));
            }
            if (code != 0 && !result.containsKey("error")) {
                result.put("error", "桥接退出码 " + code + ": "
                        + stderr.substring(0, Math.min(500, stderr.length())));
            }
        } catch (Exception e) {
            log.error("[EsgBridgeService] 桥接调用失败 cmd={}", String.join(" ", cmd), e);
            result.put("error", "桥接调用异常: " + e.getMessage());
        }
        return result;
    }

    // ============================================================
    // 辅助
    // ============================================================

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    /**
     * <p>对象转 JSON 字符串 (异常转空串, 不阻断流程)</p>
     *
     * @param o 对象
     * @return JSON 字符串
     */
    private String toJson(Object o) {
        try {
            return om.writeValueAsString(o);
        } catch (Exception e) {
            log.warn("[EsgBridgeService] JSON 序列化失败: {}", e.getMessage());
            return null;
        }
    }
}
