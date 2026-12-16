package com.prcp.business.params.operatingcost;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.prcp.common.exception.BizException;
import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <p>运营成本补录 Service</p>
 *
 * <p>核心职责:
 * <ol>
 *   <li>列表查询 (4 个过滤条件) + 汇总统计</li>
 *   <li>下拉选项 (schemes / months)</li>
 *   <li>新增 (主键 {scheme_code}_{YYYYMM} + 月份归一化 + 校验)</li>
 *   <li>LambdaUpdateWrapper partial update</li>
 *   <li>软删 (改写 id 留痕, 允许同月重录)</li>
 * </ol>
 * </p>
 *
 * <p>关键约定:
 * <ul>
 *   <li>主键: {scheme_code}_{YYYYMM} (例: GLOBAL_202601)</li>
 *   <li>月份归一化: 接受 yyyy-MM / yyyy-MM-dd / yyyyMM, 统一取当月 1 号</li>
 *   <li>软删除: is_deleted=1 且 id 改写为 {原id}#DEL{微秒}{随机}</li>
 *   <li>默认值: status='ACTIVE', operating_cost=0</li>
 *   <li>主键冲突兜底: 已存在时抛 badRequest</li>
 * </ul>
 * </p>
 *
 * <p>对位 Python 版 PRCP app/routers/operating_cost.py, 两版共用 prcp_db 同一张表。</p>
 *
 * @author zhanghh
 * @since 2026-12-16
 * @see com.prcp.business.params.operatingcost.OperatingCostMapper
 * @see com.prcp.business.params.operatingcost.OperatingCostEntity
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperatingCostService extends ServiceImpl<OperatingCostMapper, OperatingCostEntity> {

    /** 全行通用方案编码 */
    public static final String GLOBAL_SCHEME = "GLOBAL";

    private final OperatingCostMapper operatingCostMapper;

    /** yyyyMM 格式化器（主键月份段） */
    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyyMM");

    /**
     * <p>列表查询 + 汇总统计 (4 个过滤条件, 空串视为无过滤)</p>
     *
     * @param schemeCode 方案编码 (可选)
     * @param startMonth 起始月份 yyyy-MM (可选)
     * @param endMonth   结束月份 yyyy-MM (可选)
     * @param keyword    关键字 (可选)
     * @return R.ok({items, total, summary})
     */
    public R<Map<String, Object>> query(String schemeCode, String startMonth, String endMonth, String keyword) {
        String sc = (schemeCode == null || schemeCode.isEmpty()) ? null : schemeCode;
        String kw = (keyword == null || keyword.isEmpty()) ? null : keyword.trim();
        LocalDate sm = (startMonth == null || startMonth.isEmpty()) ? null : normalizeMonth(startMonth);
        LocalDate em = (endMonth == null || endMonth.isEmpty()) ? null : normalizeMonth(endMonth);

        List<Map<String, Object>> rows = operatingCostMapper.query(sc, sm, em, kw);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("items", rows);
        resp.put("total", rows.size());
        resp.put("summary", buildSummary(rows));
        return R.ok(resp);
    }

    /**
     * <p>汇总统计 (合计 / 月均 / 平均比例 / 覆盖月份数)</p>
     *
     * @param rows 查询结果
     * @return 汇总 Map
     */
    private Map<String, Object> buildSummary(List<Map<String, Object>> rows) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal ratioSum = BigDecimal.ZERO;
        int ratioCount = 0;
        Set<String> months = new LinkedHashSet<>();

        for (Map<String, Object> r : rows) {
            Object cost = r.get("operatingCost");
            if (cost instanceof BigDecimal bd) {
                total = total.add(bd);
            } else if (cost instanceof Number n) {
                total = total.add(BigDecimal.valueOf(n.doubleValue()));
            }
            Object ratio = r.get("operatingCostRatio");
            if (ratio instanceof BigDecimal bd) {
                ratioSum = ratioSum.add(bd);
                ratioCount++;
            } else if (ratio instanceof Number n) {
                ratioSum = ratioSum.add(BigDecimal.valueOf(n.doubleValue()));
                ratioCount++;
            }
            Object pm = r.get("periodMonth");
            if (pm != null) {
                months.add(pm.toString().substring(0, Math.min(7, pm.toString().length())));
            }
        }

        Map<String, Object> s = new LinkedHashMap<>();
        s.put("count", rows.size());
        s.put("total_operating_cost", total);
        s.put("avg_operating_cost", rows.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(rows.size()), 6, java.math.RoundingMode.HALF_UP));
        s.put("avg_ratio", ratioCount == 0 ? null
                : ratioSum.divide(BigDecimal.valueOf(ratioCount), 8, java.math.RoundingMode.HALF_UP));
        s.put("month_count", months.size());
        s.put("min_month", months.stream().min(String::compareTo).orElse(null));
        s.put("max_month", months.stream().max(String::compareTo).orElse(null));
        return s;
    }

    /**
     * <p>下拉选项 (schemes + months)</p>
     *
     * @return R.ok({schemes, months})
     */
    public R<Map<String, Object>> listOptions() {
        List<Map<String, Object>> rows = operatingCostMapper.listOptionsRaw();
        List<Map<String, Object>> schemes = new ArrayList<>();
        List<String> months = new ArrayList<>();

        // GLOBAL 置首
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("id", null);
        global.put("schemeCode", GLOBAL_SCHEME);
        global.put("schemeName", "全行通用（GLOBAL）");
        global.put("status", "ACTIVE");
        schemes.add(global);

        for (Map<String, Object> r : rows) {
            String bucket = String.valueOf(r.get("bucket"));
            if ("schemes".equals(bucket)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", r.get("id"));
                m.put("schemeCode", r.get("code"));
                m.put("schemeName", r.get("name"));
                m.put("status", r.get("status"));
                schemes.add(m);
            } else if ("months".equals(bucket)) {
                Object pm = r.get("period_month");
                if (pm != null) {
                    months.add(pm.toString());
                }
            }
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("schemes", schemes);
        resp.put("months", months);
        return R.ok(resp);
    }

    /**
     * <p>新增 (主键生成 + 月份归一化 + 校验 + 主键冲突兜底)</p>
     *
     * @param e 运营成本实体 (periodMonth 必填)
     * @return R.ok({id, ok}); 主键冲突或校验失败时抛 BizException
     */
    @Transactional
    public R<Map<String, Object>> create(OperatingCostEntity e) {
        if (e.getPeriodMonth() == null || e.getPeriodMonth().isEmpty())
            throw BizException.badRequest("月份不能为空");

        // 月份归一化：接受 yyyy-MM / yyyy-MM-dd / yyyyMM，统一取当月 1 号
        LocalDate pm = normalizeMonth(e.getPeriodMonth());
        e.setPeriodMonthDate(pm);

        String schemeCode = (e.getSchemeCode() == null || e.getSchemeCode().isEmpty())
                ? GLOBAL_SCHEME : e.getSchemeCode().trim();
        e.setSchemeCode(schemeCode);

        if (e.getOperatingCost() == null) e.setOperatingCost(BigDecimal.ZERO);
        if (e.getOperatingCost().signum() < 0) throw BizException.badRequest("运营成本值不能为负");
        if (e.getOperatingCostRatio() != null && e.getOperatingCostRatio().signum() < 0)
            throw BizException.badRequest("运营成本比例不能为负");
        if (e.getStatus() == null || e.getStatus().isEmpty()) e.setStatus("ACTIVE");

        // 主键：{scheme_code}_{YYYYMM}
        String id = schemeCode + "_" + pm.format(YM);
        e.setId(id);

        // 主键冲突兜底（区分"本月已有记录"与"本月曾录入后被删"）
        if (operatingCostMapper.selectById(id) != null) {
            throw BizException.badRequest("该方案该月份已存在：" + schemeCode + " / " + pm.toString().substring(0, 7));
        }

        e.setIsDeleted(0);
        if (!save(e)) return R.fail("新增失败");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", id);
        resp.put("ok", true);
        return R.ok(resp);
    }

    /**
     * <p>更新 (partial, 使用 LambdaUpdateWrapper 仅 SET 非 null 字段)</p>
     *
     * @param id 主键 ID (必填)
     * @param e  待更新字段
     * @return R.ok({ok, id, updated}); 不存在时抛 notFound
     */
    public R<Map<String, Object>> update(String id, OperatingCostEntity e) {
        if (id == null || id.isEmpty()) throw BizException.badRequest("id 不能为空");

        LambdaUpdateWrapper<OperatingCostEntity> uw = new LambdaUpdateWrapper<>();
        uw.eq(OperatingCostEntity::getId, id).eq(OperatingCostEntity::getIsDeleted, 0);

        if (e.getOperatingCost() != null) {
            if (e.getOperatingCost().signum() < 0) throw BizException.badRequest("运营成本值不能为负");
            uw.set(OperatingCostEntity::getOperatingCost, e.getOperatingCost());
        }
        if (e.getOperatingCostRatio() != null) {
            if (e.getOperatingCostRatio().signum() < 0) throw BizException.badRequest("运营成本比例不能为负");
            uw.set(OperatingCostEntity::getOperatingCostRatio, e.getOperatingCostRatio());
        }
        if (e.getRemark() != null)     uw.set(OperatingCostEntity::getRemark, e.getRemark());
        if (e.getStatus() != null)     uw.set(OperatingCostEntity::getStatus, e.getStatus());
        uw.set(OperatingCostEntity::getUpdatedAt, java.time.LocalDateTime.now());

        String sqlSet = uw.getSqlSet();
        if (sqlSet == null || sqlSet.isEmpty()) {
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("ok", true);
            resp.put("id", id);
            resp.put("updated", 0);
            return R.ok(resp);
        }

        int rows = operatingCostMapper.update(null, uw);
        if (rows == 0) throw BizException.notFound("记录不存在");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("id", id);
        resp.put("updated", rows);
        return R.ok(resp);
    }

    /**
     * <p>软删除 (is_deleted=1 且 id 改写为 {原id}#DEL{微秒}{随机})</p>
     *
     * <p>改写 id 的目的: 让「删后重录同月」不再撞主键, 同时保留删除时点可追溯。</p>
     *
     * @param id  主键 ID (必填)
     * @param uid 操作人
     * @return R.ok({ok, id}); 不存在时抛 notFound
     */
    public R<Map<String, Object>> delete(String id, Long uid) {
        if (id == null || id.isEmpty()) throw BizException.badRequest("id 不能为空");
        int rows = operatingCostMapper.softDelete(id, uid);
        if (rows == 0) throw BizException.notFound("记录不存在");

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("id", id);
        return R.ok(resp);
    }

    /**
     * <p>月份归一化: 接受 yyyy-MM / yyyy-MM-dd / yyyyMM, 统一取当月 1 号</p>
     *
     * @param s 月份字符串
     * @return 当月 1 号
     */
    public static LocalDate normalizeMonth(String s) {
        if (s == null || s.isEmpty()) throw BizException.badRequest("月份不能为空");
        String v = s.trim();
        try {
            if (v.length() == 6 && v.chars().allMatch(Character::isDigit)) {
                return LocalDate.of(Integer.parseInt(v.substring(0, 4)),
                        Integer.parseInt(v.substring(4, 6)), 1);
            }
            if (v.length() >= 7 && v.charAt(4) == '-') {
                return LocalDate.of(Integer.parseInt(v.substring(0, 4)),
                        Integer.parseInt(v.substring(5, 7)), 1);
            }
            throw BizException.badRequest("月份格式非法：" + s + "（应为 YYYY-MM）");
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("月份格式非法：" + s + "（应为 YYYY-MM）");
        }
    }
}
