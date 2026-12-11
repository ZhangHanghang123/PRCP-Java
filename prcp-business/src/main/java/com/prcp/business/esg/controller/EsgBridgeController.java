package com.prcp.business.esg.controller;

import com.prcp.business.esg.service.EsgBridgeService;
import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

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
}
