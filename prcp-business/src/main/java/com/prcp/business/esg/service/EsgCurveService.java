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
 * <p>ESG 曲线维护 (原始曲线值): 列表 / 分源统计 / 单日点值 / 按期限取点值</p>
 *
 * <p>核心职责:
 * <ol>
 *   <li>曲线列表 (分页 + source/日期过滤)</li>
 *   <li>按 source 分组汇总</li>
 *   <li>按 (curve_date, source) 取曲线参数</li>
 *   <li>按期限数组取即期点值</li>
 * </ol>
 * </p>
 *
 * <p>关键约定:
 * <ul>
 *   <li>口径: 中债即期点值 (SPOT) —— 不做模型参数还原, 不外推</li>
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
        List<Map<String, Object>> items = mapper.selectSpotByDateAndSource(curveDate, emptyToNull(source));
        if (items == null || items.isEmpty()) throw BizException.badRequest("curve_date=" + curveDate + " 未找到");
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", items);
        return R.ok(resp);
    }

    /**
     * <p>曲线点值查询 (按 tenor 月份数组) — 对位 Python 版 {@code POST /esg/curves/{date}/rates}</p>
     *
     * <p><b>单一口径</b>: 曲线库只保留 CNYBOND 中债国债即期曲线 ({@code curve_type='SPOT'}),
     * 直接取各期限的点值, <b>不做任何参数还原、不外推</b>。
     * 请求的期限若不在点值表内则该位为 null, 并在 {@code missingTenors} 里列出缺失期限。</p>
     *
     * <p>⚠️ 历史实现按 curve_type 分流支持 SVENSSON 参数口径 —— 该口径已随
     * 「只保留 CNYBOND」的数据清理一并下线 (自研 HJM 链路同时移除)。</p>
     *
     * @param curveDate 曲线日期 yyyy-MM-dd (必填)
     * @param body      含 source (可选, 缺省 CNYBOND) + tenors (月数列表, 必填)
     * @return R.ok({items:[{source, curveType, curveDate, tenorsMonths, ratesPct, ratesDecimal,
     *         pointRows, quoteConvention, missingTenors}]})
     */
    public R<Map<String, Object>> svenssonRates(String curveDate, Map<String, Object> body) {
        String src = toStr(body.get("source"));
        if (src == null || src.isEmpty()) src = "CNYBOND";
        Object tenorsObj = body.get("tenors");
        if (!(tenorsObj instanceof List) || ((List<?>) tenorsObj).isEmpty())
            throw BizException.badRequest("tenors 必填且至少 1 个");

        int[] tenors = new int[((List<?>) tenorsObj).size()];
        for (int i = 0; i < tenors.length; i++) {
            Object o = ((List<?>) tenorsObj).get(i);
            tenors[i] = o instanceof Number ? ((Number) o).intValue() : Integer.parseInt(o.toString());
        }

        List<Map<String, Object>> spotRows = mapper.selectSpotByDateAndSource(curveDate, emptyToNull(src));
        if (spotRows.isEmpty()) throw BizException.badRequest("curve_date=" + curveDate + " 未找到");

        Map<Integer, Double> spotMap = new LinkedHashMap<>();
        List<Map<String, Object>> pointRows = new ArrayList<>();
        for (Map<String, Object> r : spotRows) {
            Object tm = r.get("tenorMonths");
            Object sp = r.get("spotPercent");
            if (tm instanceof Number && sp != null) {
                spotMap.put(((Number) tm).intValue(), Double.parseDouble(sp.toString()));
            }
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

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", List.of(r));
        return R.ok(resp);
    }

    // ============ 工具 ============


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