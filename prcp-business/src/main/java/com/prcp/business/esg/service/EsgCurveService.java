package com.prcp.business.esg.service;

import com.prcp.business.esg.entity.EsgCurvePoint;
import com.prcp.business.esg.mapper.EsgCurvePointMapper;
import com.prcp.common.exception.BizException;
import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * <p>ESG Svensson 曲线 CRUD + 单日还原 (6 端点: list/sources/get/upsert/bulk/rates)</p>
 *
 * <p>核心职责:
 * <ol>
 *   <li>曲线列表 (分页 + source/日期过滤)</li>
 *   <li>按 source 分组汇总</li>
 *   <li>按 (curve_date, source) 取曲线参数</li>
 *   <li>单条 upsert (校验 lambda1/lambda2 > 0)</li>
 *   <li>批量 upsert (失败明细)</li>
 *   <li>Svensson 还原利率 (按 tenor 月份)</li>
 * </ol>
 * </p>
 *
 * <p>关键约定:
 * <ul>
 *   <li>Svensson 参数: theta0/theta1/theta2/theta3 + lambda1/lambda2</li>
 *   <li>校验: lambda1 > 0 且 lambda2 > 0</li>
 *   <li>默认 source: CUSTOM (缺省填值)</li>
 *   <li>利率单位: 还原结果同时输出 percent (%) 和 decimal (小数) 两种</li>
 * </ul>
 * </p>
 *
 * @author zhanghh
 * @since 2026-10-09
 * @see com.prcp.business.esg.mapper.EsgCurvePointMapper
 * @see com.prcp.business.esg.entity.EsgCurvePoint
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EsgCurveService {

    private final EsgCurvePointMapper mapper;

    /**
     * <p>曲线列表 (分页 + source/日期过滤)</p>
     *
     * @param source    数据源 (可选)
     * @param startDate 起始日期 yyyy-MM-dd (可选)
     * @param endDate   结束日期 yyyy-MM-dd (可选)
     * @param page      页码 (从 1 开始)
     * @param pageSize  每页条数
     * @return R.ok(Map.of("items"/"total"/"page"/"pageSize", ...))
     */
    public R<Map<String, Object>> listCurves(String source, String startDate, String endDate,
                                              int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        List<Map<String, Object>> items = mapper.listCurves(emptyToNull(source), emptyToNull(startDate), emptyToNull(endDate), pageSize, offset);
        int total = mapper.countCurves(emptyToNull(source), emptyToNull(startDate), emptyToNull(endDate));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        resp.put("total", total);
        resp.put("page", page);
        resp.put("pageSize", pageSize);
        return R.ok(resp);
    }

    /**
     * <p>按 source 分组汇总 (用于下拉选项)</p>
     *
     * @return R.ok(Map.of("items", list))
     */
    public R<Map<String, Object>> curveSources() {
        List<Map<String, Object>> items = mapper.groupBySource();
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        return R.ok(resp);
    }

    /**
     * <p>按 (curve_date, source) 取曲线参数列表</p>
     *
     * @param curveDate 曲线日期 yyyy-MM-dd (必填)
     * @param source    数据源 (可选)
     * @return R.ok(Map.of("items", list)); 未找到时抛 badRequest
     */
    public R<Map<String, Object>> getCurve(String curveDate, String source) {
        List<Map<String, Object>> items = mapper.selectByDateAndSource(curveDate, emptyToNull(source));
        if (items == null || items.isEmpty()) throw BizException.badRequest("curve_date=" + curveDate + " 未找到");
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        return R.ok(resp);
    }

    /**
     * <p>单条曲线 upsert (校验 lambda1>0 且 lambda2>0)</p>
     *
     * @param body 含 curve_date/source/theta0..theta3/lambda1/lambda2/raw_data_json/description
     * @return R.ok(Map.of("id"/"curveDate"/"source"/"ok", true))
     */
    public R<Map<String, Object>> upsertCurve(Map<String, Object> body) {
        String cd = toStr(firstNonNull(body.get("curveDate"), body.get("curve_date")));
        if (cd == null) throw BizException.badRequest("curve_date 必填");
        String src = toStr(firstNonNull(body.get("source"), body.get("source")));
        if (src == null) src = "CUSTOM";
        // 校验 lambda > 0
        BigDecimal l1 = toBigDecimal(firstNonNull(body.get("lambda1"), body.get("lambda1")));
        BigDecimal l2 = toBigDecimal(firstNonNull(body.get("lambda2"), body.get("lambda2")));
        if (l1 == null || l1.compareTo(BigDecimal.ZERO) <= 0)
            throw BizException.badRequest("lambda1 必须 > 0");
        if (l2 == null || l2.compareTo(BigDecimal.ZERO) <= 0)
            throw BizException.badRequest("lambda2 必须 > 0");

        EsgCurvePoint p = new EsgCurvePoint();
        try { p.setCurveDate(LocalDate.parse(cd)); } catch (Exception e) { throw BizException.badRequest("curve_date 格式错误"); }
        p.setSource(src);
        p.setTheta0(toBigDecimal(firstNonNull(body.get("theta0"), body.get("theta0"))));
        p.setTheta1(toBigDecimal(firstNonNull(body.get("theta1"), body.get("theta1"))));
        p.setTheta2(toBigDecimal(firstNonNull(body.get("theta2"), body.get("theta2"))));
        p.setTheta3(toBigDecimal(firstNonNull(body.get("theta3"), body.get("theta3"))));
        p.setLambda1(l1);
        p.setLambda2(l2);
        Object raw = body.get("rawDataJson");
        if (raw == null) raw = body.get("raw_data_json");
        if (raw != null) p.setRawDataJson(raw.toString());
        p.setDescription(toStr(body.get("description")));
        p.setCreatedBy(1L);
        p.setUpdatedBy(1L);

        mapper.upsertCurve(p);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", p.getId());
        resp.put("curveDate", cd);
        resp.put("source", src);
        resp.put("ok", true);
        return R.ok(resp);
    }

    /**
     * <p>批量 upsert (逐条调 upsertCurve, 失败明细返回)</p>
     *
     * @param points 曲线参数列表 (每条同 upsertCurve body)
     * @return R.ok(Map.of("success"/"failed"/"failDetails", ...))
     */
    public R<Map<String, Object>> bulkUpsert(List<Map<String, Object>> points) {
        if (points == null || points.isEmpty()) throw BizException.badRequest("points 不能为空");
        int nSuccess = 0;
        List<Map<String, Object>> nFail = new ArrayList<>();
        for (Map<String, Object> pt : points) {
            try {
                R<Map<String, Object>> r = upsertCurve(pt);
                if (r.getCode() == 200) nSuccess++;
                else nFail.add(pt);
            } catch (Exception e) {
                nFail.add(pt);
            }
        }
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", nSuccess);
        resp.put("failed", nFail.size());
        resp.put("failDetails", nFail);
        return R.ok(resp);
    }

    /**
     * <p>曲线还原利率 (按 tenor 月份数组) — 对位 Python 版 {@code POST /esg/curves/{date}/rates}</p>
     *
     * <p><b>双口径支持</b>:</p>
     * <ul>
     *   <li>{@code curve_type='SVENSSON'} — 用 6 参数还原到指定期限 (ECB/FRB/CUSTOM/BANK)</li>
     *   <li>{@code curve_type='SPOT'} — 直接取该期限的即期点值, <b>不做参数还原</b>
     *       (CNYBOND 中债国债即期曲线, 真实数据)。<b>不外推</b> — 请求的期限若不在
     *       点值表内则该期限缺失, 由调用方决定是否报错。</li>
     * </ul>
     *
     * <p>⚠️ 早期实现只查 SVENSSON 行且直接 doubleValue(), 遇到 SPOT 行 (θ 参数为 NULL)
     * 会 NPE —— Python 版同位置也是 500。现按口径分流, 两种源都能正常还原。</p>
     *
     * @param curveDate 曲线日期 yyyy-MM-dd (必填)
     * @param body      含 source (可选) + tenors (月数列表, 必填)
     * @return R.ok({items:[{source, curveType, curveDate, tenorsMonths, ratesPct, ratesDecimal}]})
     */
    public R<Map<String, Object>> svenssonRates(String curveDate, Map<String, Object> body) {
        String src = toStr(body.get("source"));
        Object tenorsObj = body.get("tenors");
        if (!(tenorsObj instanceof List) || ((List<?>) tenorsObj).isEmpty())
            throw BizException.badRequest("tenors 必填且至少 1 个");

        int[] tenors = new int[((List<?>) tenorsObj).size()];
        for (int i = 0; i < tenors.length; i++) {
            Object o = ((List<?>) tenorsObj).get(i);
            tenors[i] = o instanceof Number ? ((Number) o).intValue() : Integer.parseInt(o.toString());
        }

        List<Map<String, Object>> results = new ArrayList<>();

        // ① SVENSSON 参数口径 → 按 6 参数还原
        List<Map<String, Object>> paramRows = mapper.selectByDateAndSource(curveDate, emptyToNull(src));
        for (Map<String, Object> c : paramRows) {
            double t0 = num(c.get("theta0"));
            double t1 = num(c.get("theta1"));
            double t2 = num(c.get("theta2"));
            double t3 = num(c.get("theta3"));
            double l1 = num(c.get("lambda1"));
            double l2 = num(c.get("lambda2"));
            SvenssonCurve curve = new SvenssonCurve(t0, t1, t2, t3, l1, l2);

            double[] pct = curve.yieldsPct(tenors);
            double[] dec = new double[pct.length];
            for (int i = 0; i < pct.length; i++) dec[i] = pct[i] / 100.0;

            Map<String, Object> r = new LinkedHashMap<>();
            r.put("source", c.get("source"));
            r.put("curveType", "SVENSSON");
            r.put("curveDate", curveDate);
            r.put("tenorsMonths", tenorsObj);
            r.put("ratesPct", pct);
            r.put("ratesDecimal", dec);
            r.put("params", paramsOf(t0, t1, t2, t3, l1, l2));
            results.add(r);
        }

        // ② SPOT 点值口径 → 直接取点值 (真实中债即期曲线, 不做还原)
        List<Map<String, Object>> spotRows = mapper.selectSpotByDateAndSource(curveDate, emptyToNull(src));
        if (!spotRows.isEmpty()) {
            Map<Integer, Double> spotMap = new LinkedHashMap<>();
            for (Map<String, Object> r : spotRows) {
                Object tm = r.get("tenorMonths");
                Object sp = r.get("spotPercent");
                if (tm instanceof Number && sp != null) {
                    spotMap.put(((Number) tm).intValue(), Double.parseDouble(sp.toString()));
                }
            }
            // 期限表本身 (含未请求的期限), 供前端展示完整期限明细
            List<Map<String, Object>> pointRows = new ArrayList<>();
            for (Map<String, Object> r : spotRows) {
                Map<String, Object> pr = new LinkedHashMap<>();
                pr.put("tenorMonths", r.get("tenorMonths"));
                pr.put("spotPercent", r.get("spotPercent"));
                pointRows.add(pr);
            }

            // 请求的期限中, 库里有的取点值, 没有的置 null (不外推)
            Double[] pct = new Double[tenors.length];
            Double[] dec = new Double[tenors.length];
            List<Object> missing = new ArrayList<>();
            for (int i = 0; i < tenors.length; i++) {
                Double v = spotMap.get(tenors[i]);
                pct[i] = v;
                dec[i] = v == null ? null : v / 100.0;
                if (v == null) missing.add(tenors[i]);
            }

            Map<String, Object> r = new LinkedHashMap<>();
            r.put("source", spotRows.get(0).get("source"));
            r.put("curveType", "SPOT");
            r.put("curveDate", curveDate);
            r.put("tenorsMonths", tenorsObj);
            r.put("ratesPct", pct);
            r.put("ratesDecimal", dec);
            r.put("pointRows", pointRows);
            r.put("quoteConvention", spotRows.get(0).get("quoteConvention"));
            if (!missing.isEmpty()) r.put("missingTenors", missing);
            results.add(r);
        }

        if (results.isEmpty()) throw BizException.badRequest("curve_date=" + curveDate + " 未找到");
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", results);
        return R.ok(resp);
    }

    /**
     * <p>把 6 个 Svensson 参数组装成可读结构 (含中文含义)</p>
     *
     * @param t0 θ₀ 水平
     * @param t1 θ₁ 斜率
     * @param t2 θ₂ 第一曲度
     * @param t3 θ₃ 第二曲度
     * @param l1 λ₁ 衰减系数 1
     * @param l2 λ₂ 衰减系数 2
     * @return 参数明细
     */
    private Map<String, Object> paramsOf(double t0, double t1, double t2, double t3,
                                         double l1, double l2) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("theta0", t0); p.put("theta0Label", "θ₀ 水平");
        p.put("theta1", t1); p.put("theta1Label", "θ₁ 斜率");
        p.put("theta2", t2); p.put("theta2Label", "θ₂ 第一曲度");
        p.put("theta3", t3); p.put("theta3Label", "θ₃ 第二曲度");
        p.put("lambda1", l1); p.put("lambda1Label", "λ₁ 衰减1");
        p.put("lambda2", l2); p.put("lambda2Label", "λ₂ 衰减2");
        return p;
    }

    /** null 安全的 double 取值 */
    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0d;
    }

    // ============ 工具 ============

    /**
     * <p>加载某方案的曲线点列表 (fit-pca 用, 按 curve_date ASC)</p>
     *
     * @param source    数据源 (可选)
     * @param startDate 起始日期 yyyy-MM-dd (可选)
     * @param endDate   结束日期 yyyy-MM-dd (可选)
     * @return 曲线点 Map 列表
     */
    public List<Map<String, Object>> rangePoints(String source, String startDate, String endDate) {
        return mapper.rangePoints(source, startDate, endDate);
    }

    private static String emptyToNull(String s) { return (s == null || s.isEmpty()) ? null : s; }
    private static String toStr(Object o) { return o == null ? null : o.toString().trim(); }
    private static BigDecimal toBigDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal) return (BigDecimal) o;
        if (o instanceof Number) return new BigDecimal(o.toString());
        try { return new BigDecimal(o.toString()); } catch (Exception e) { return null; }
    }
    private static Object firstNonNull(Object... vals) {
        for (Object v : vals) if (v != null) return v;
        return null;
    }
}