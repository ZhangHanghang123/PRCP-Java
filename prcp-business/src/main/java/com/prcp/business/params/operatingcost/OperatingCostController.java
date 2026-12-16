package com.prcp.business.params.operatingcost;

import com.prcp.common.result.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * <p>运营成本补录 Controller</p>
 *
 * <p>业务背景: 运营成本是账本引擎的月度现金流出项。citideepalm 当前只接受固定月额
 * ({@code operating_cost.monthly_total}), 本模块提供按月补录口径, 供引擎接入前
 * 先行留痕与维护。</p>
 *
 * <p>核心端点:
 * <ul>
 *   <li>GET /operating-cost — 列表 + 汇总统计</li>
 *   <li>GET /operating-cost/options — 下拉选项 (方案 / 已录入月份)</li>
 *   <li>POST /operating-cost — 新增</li>
 *   <li>PUT /operating-cost/{id} — 部分更新</li>
 *   <li>DELETE /operating-cost/{id} — 软删</li>
 * </ul>
 * </p>
 *
 * <p>REST 前缀: {@code /operating-cost} (对位 Python app/routers/operating_cost.py)</p>
 * <p>权限要求: 登录用户 (Bearer Token)</p>
 *
 * @author zhanghh
 * @since 2026-12-16
 * @see com.prcp.business.params.operatingcost.OperatingCostService
 */
@Slf4j
@RestController
@RequestMapping("/operating-cost")
@RequiredArgsConstructor
public class OperatingCostController {

    private final OperatingCostService svc;

    /**
     * <p>列表查询 (默认过滤 is_deleted=0)</p>
     *
     * <pre>
     * GET /operating-cost
     * Query: schemeCode (String, optional) - 方案编码, GLOBAL=全行通用
     *        startMonth (yyyy-MM, optional) - 起始月份
     *        endMonth   (yyyy-MM, optional) - 结束月份
     *        keyword    (String, optional) - 模糊搜索 (方案编码 / 备注)
     *
     * Response: R.ok({items: [...], total, summary})
     * </pre>
     *
     * @param schemeCode 方案编码 (可选)
     * @param startMonth 起始月份 yyyy-MM (可选)
     * @param endMonth   结束月份 yyyy-MM (可选)
     * @param keyword    模糊搜索关键字 (可选)
     * @return R.ok({items, total, summary})
     */
    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(required = false) String schemeCode,
            @RequestParam(required = false) String startMonth,
            @RequestParam(required = false) String endMonth,
            @RequestParam(required = false) String keyword) {
        return svc.query(schemeCode, startMonth, endMonth, keyword);
    }

    /**
     * <p>下拉选项 (账户册方案 + GLOBAL + 已录入月份)</p>
     *
     * <pre>
     * GET /operating-cost/options
     * Response: R.ok({schemes: [...], months: [...]})
     * </pre>
     *
     * @return R.ok(下拉选项)
     */
    @GetMapping("/options")
    public R<Map<String, Object>> options() {
        return svc.listOptions();
    }

    /**
     * <p>新增运营成本补录 (主键 = {scheme_code}_{YYYYMM})</p>
     *
     * <pre>
     * POST /operating-cost
     * Body: { schemeCode?, schemeId?, periodMonth: "2026-01",
     *         operatingCost: 10733000000.0, operatingCostRatio?: 0.02,
     *         remark?, status? }
     * Response: R.ok({id, ok})
     * </pre>
     *
     * @param e 运营成本实体
     * @return R.ok({id, ok})
     */
    @PostMapping
    public R<Map<String, Object>> create(@RequestBody OperatingCostEntity e) {
        return svc.create(e);
    }

    /**
     * <p>更新 (partial, 仅 SET 非 null 字段)</p>
     *
     * <pre>
     * PUT /operating-cost/{id}
     * Body: { operatingCost?, operatingCostRatio?, remark?, status? }
     * Response: R.ok({ok, id, updated})
     * </pre>
     *
     * @param id 主键 ID
     * @param e 待更新字段
     * @return R.ok({ok, id, updated})
     */
    @PutMapping("/{id}")
    public R<Map<String, Object>> update(@PathVariable String id,
                                         @RequestBody OperatingCostEntity e) {
        return svc.update(id, e);
    }

    /**
     * <p>软删除 (is_deleted=1, id 改写为 {原id}#DEL{微秒}{随机}, 允许同月重录)</p>
     *
     * <pre>
     * DELETE /operating-cost/{id}
     * Response: R.ok({ok, id})
     * </pre>
     *
     * @param id 主键 ID
     * @return R.ok({ok, id})
     */
    @DeleteMapping("/{id}")
    public R<Map<String, Object>> delete(@PathVariable String id) {
        return svc.delete(id, currentUserId());
    }

    /**
     * <p>取当前登录用户 ID</p>
     *
     * <p>Java 版此处不注入用户上下文 (与同模块其他 Controller 保持一致),
     * 统一由前端透传时写入; 若后续需要精确到人, 可在此接入 SecurityContext。</p>
     *
     * @return 用户 ID, 拿不到时返回 null
     */
    private Long currentUserId() {
        return null;
    }
}
