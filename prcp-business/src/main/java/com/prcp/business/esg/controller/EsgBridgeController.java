package com.prcp.business.esg.controller;

import com.prcp.business.esg.service.EsgBridgeService;
import com.prcp.common.exception.BizException;
import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.stream.Stream;

/**
 * <p>ESG 场景工厂 · 桥接 Controller (对位 Python {@code routers/esg_bridge.py})</p>
 *
 * <p>对应设计说明书「ESG 场景工厂」四步流程的第 3、4 步:
 * 情景生成 (桥接 citideepalm HJM) 与 结果分析 (PCA + 利率情景四视图)。</p>
 *
 * <p>第 1 步方案定义见 {@link EsgSchemeController},
 * 第 2 步曲线准备见 {@link EsgCurveController}。</p>
 *
 * <pre>
 * POST /esg-bridge/generate                     生成情景包 (含 PCA 落库)
 * GET  /esg-bridge/packages                     情景包列表
 * GET  /esg-bridge/packages/{id}                情景包详情 (含 metadata)
 * GET  /esg-bridge/packages/{id}/pca            PCA 因子
 * GET  /esg-bridge/packages/{id}/scenarios      利率情景四视图分析
 * </pre>
 *
 * @author zhanghh
 * @since 2026-12-11
 * @see EsgBridgeService
 */
@RestController
@RequestMapping("/esg-bridge")
@RequiredArgsConstructor
public class EsgBridgeController {

    private final EsgBridgeService svc;

    /**
     * <p>生成情景包</p>
     *
     * <pre>
     * POST /esg-bridge/generate
     * Body: {source, start_date, end_date, n_scenarios, seed, initial_date}
     * </pre>
     *
     * @param schemeId 方案 ID (可选, 留痕用)
     * @param body     生成参数
     * @return R.ok({package_id, package_code, shape, duration_ms, metadata})
     */
    @PostMapping("/generate")
    public R<Map<String, Object>> generate(@RequestParam(value = "scheme_id", required = false) Long schemeId,
                                           @RequestBody Map<String, Object> body) {
        return svc.generate(schemeId, body);
    }

    /**
     * <p>情景包列表</p>
     *
     * @param keyword 关键词 (包编码, 可选)
     * @param status  状态 (可选)
     * @param limit   条数 (默认 50, 上限 200)
     * @return R.ok({items, total})
     */
    @GetMapping("/packages")
    public R<Map<String, Object>> listPackages(@RequestParam(value = "keyword", required = false) String keyword,
                                               @RequestParam(value = "status", required = false) String status,
                                               @RequestParam(value = "limit", required = false) Integer limit) {
        return svc.listPackages(keyword, status, limit);
    }

    /**
     * <p>情景包详情 (含 metadata 口径声明)</p>
     *
     * @param packageId 情景包 ID
     * @return R.ok(详情)
     */
    @GetMapping("/packages/{packageId}")
    public R<Map<String, Object>> packageDetail(@PathVariable Long packageId) {
        return svc.packageDetail(packageId);
    }

    /**
     * <p>PCA 因子 (3 主成分 × 180 期限的载荷/均值/解释方差 + 中心路径)</p>
     *
     * @param packageId 情景包 ID
     * @return R.ok({factors, mean_curve})
     */
    @GetMapping("/packages/{packageId}/pca")
    public R<Map<String, Object>> pcaFactors(@PathVariable Long packageId) {
        return svc.pcaFactors(packageId);
    }

    /**
     * <p>利率情景四视图分析</p>
     *
     * <p>返回曲线族 / 分位数带 / 期限结构 / 因子序列。</p>
     *
     * @param packageId  情景包 ID
     * @param curveLimit 曲线族条数 (默认 10)
     * @param month      月份索引 (默认 0)
     * @param scenario   情景索引 (默认 0)
     * @return R.ok(四视图数据)
     */
    @GetMapping("/packages/{packageId}/scenarios")
    public R<Map<String, Object>> analyzeScenarios(
            @PathVariable Long packageId,
            @RequestParam(value = "curve_limit", required = false) Integer curveLimit,
            @RequestParam(value = "month", required = false) Integer month,
            @RequestParam(value = "scenario", required = false) Integer scenario) {
        return svc.analyzeScenarios(packageId, curveLimit, month, scenario);
    }

    /**
     * <p>情景包下载 —— 导出 CSV 明细 或 NPZ 数值包</p>
     *
     * <pre>
     * GET /esg-bridge/packages/{packageId}/download?format=csv|npz
     *     &scenarios=N   只导前 N 个情景 (0/不传 = 全部)
     *     &months=0,6,12 只导指定月份索引 (不传 = 全部)
     * </pre>
     *
     * <p>CSV 契约: scenario,month,tenor_months,spot_percent,quote_convention<br>
     * NPZ 键: yields / factors / scenario_ids / months / tenors_months /
     * package_code / quote_convention</p>
     *
     * @param packageId 情景包 ID
     * @param format     csv | npz
     * @param scenarios  只导前 N 个情景
     * @param months     只导指定月份 (逗号分隔)
     */
    @GetMapping("/packages/{packageId}/download")
    public void download(@PathVariable Long packageId,
                         @RequestParam(value = "format", required = false, defaultValue = "csv") String format,
                         @RequestParam(value = "scenarios", required = false) Integer scenarios,
                         @RequestParam(value = "months", required = false) String months,
                         HttpServletResponse resp) {
        Map<String, Object> res = svc.exportScenarios(packageId, scenarios, months);
        boolean npz = "npz".equalsIgnoreCase(format);
        Path file = Paths.get(String.valueOf(res.get(npz ? "npz" : "csv")));
        if (!Files.exists(file)) throw new BizException(500, "导出文件不存在");

        String pkgCode = String.valueOf(res.getOrDefault("packageCode", "pkg"));
        String filename = pkgCode + (npz ? ".npz" : ".csv");
        long size = file.toFile().length();
        resp.setContentType(npz
                ? "application/octet-stream"
                : "text/csv; charset=UTF-8");
        resp.setHeader("Content-Disposition",
                "attachment; filename=\"" + filename + "\"; filename*=UTF-8''"
                        + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
        resp.setContentLengthLong(size);
        try (InputStream in = Files.newInputStream(file);
             OutputStream os = resp.getOutputStream()) {
            in.transferTo(os);
            os.flush();
        } catch (IOException e) {
            throw new BizException(500, "导出文件读取失败: " + e.getMessage());
        } finally {
            // 清理临时目录
            try {
                Path dir = Paths.get(String.valueOf(res.get("dir")));
                if (Files.isDirectory(dir)) {
                    try (Stream<Path> s = Files.list(dir)) {
                        s.forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignore) { } });
                    }
                    Files.deleteIfExists(dir);
                }
            } catch (Exception ignore) { }
        }
    }
}
