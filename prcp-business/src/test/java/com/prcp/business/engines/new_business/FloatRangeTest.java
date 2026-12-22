package com.prcp.business.engines.new_business;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <p>浮动范围约束的引擎级对齐测试 (对位 Python {@code scripts/verify_float_range.py})</p>
 *
 * <p>Python 版 8 个场景的期望值全部来自其脚本内的 assert 断言, 此处逐条对齐。</p>
 *
 * <p>基准参数:
 * <pre>
 *   rhythm_weight = 8.3333 (%)
 *   year_target   = 1e9      (年目标增量 10 亿)
 *   base_balance  = 1e9      (上月末余额 10 亿)
 *   未约束投放 RAW = 1e9 × 8.3333% = 83,333,000
 * </pre>
 * </p>
 *
 * @author zhanghh
 * @since 2026-12-22
 */
public class FloatRangeTest {

    private static final BigDecimal YT = new BigDecimal("1000000000");   // 1e9
    private static final BigDecimal BB = new BigDecimal("1000000000");   // 1e9
    private static final BigDecimal W  = new BigDecimal("8.3333");
    private static final BigDecimal WAN = new BigDecimal("10000");
    private static final BigDecimal YI  = new BigDecimal("100000000");

    /** 未受约束时的当月投放 */
    private static BigDecimal raw() {
        return YT.multiply(W).divide(BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP);
    }

    private static BigDecimal add(int growthType, int floatType, BigDecimal floatValue,
                                  BigDecimal floatUnitScale) {
        Map<String, BigDecimal> r = BucketMath.computeMonthNewV2(
                growthType, YT, W, BigDecimal.ZERO,
                floatType, floatValue, floatUnitScale, BB);
        return r.get("add");
    }

    // ================================================================
    // 场景 1: 无浮动范围 → 不截断 (存量方案行为不变)
    // ================================================================
    @Test
    public void scenario1_noFloatNoClamp() {
        BigDecimal a = add(1, 0, null, WAN);
        assertEquals(0, raw().compareTo(a), "无约束时不应截断, 实际=" + a);
    }

    // ================================================================
    // 场景 2: 浮动比例 5% (上限 = 10 亿 × 5% = 5000 万 < 投放 8333 万 → 截断)
    // ================================================================
    @Test
    public void scenario2_ratio5pctClamp() {
        BigDecimal a = add(1, 1, new BigDecimal("5"), WAN);
        assertEquals(0, new BigDecimal("50000000").compareTo(a),
                "应截断到上限 5000 万, 实际=" + a);
    }

    // ================================================================
    // 场景 3: 浮动比例 50% (上限 5 亿 > 投放 8333 万 → 不截断)
    // ================================================================
    @Test
    public void scenario3_ratio50pctNoClamp() {
        BigDecimal a = add(1, 1, new BigDecimal("50"), WAN);
        assertEquals(0, raw().compareTo(a), "未超限不应截断, 实际=" + a);
    }

    // ================================================================
    // 场景 4: 绝对金额 1000 万 (WAN → ×1e4 = 1 亿上限 → 截断)
    // ================================================================
    @Test
    public void scenario4_amountWanClamp() {
        BigDecimal a = add(1, 2, new BigDecimal("1000"), WAN);
        assertEquals(0, new BigDecimal("10000000").compareTo(a),
                "应截断到 1000 万, 实际=" + a);
    }

    // ================================================================
    // 场景 5: 绝对金额 1 亿元 (YI → ×1e8 = 10 亿上限 → 不截断)
    // ================================================================
    @Test
    public void scenario5_amountYiNoClamp() {
        BigDecimal a = add(1, 2, BigDecimal.ONE, YI);
        assertEquals(0, raw().compareTo(a), "未超限不应截断, 实际=" + a);
    }

    // ================================================================
    // 场景 6: 负向 (缩表) 同样受限 —— 上限对称
    // ================================================================
    @Test
    public void scenario6_negativeSymmetric() {
        // growth_type=4 且 year_target 为负 → add 为负
        Map<String, BigDecimal> r = BucketMath.computeMonthNewV2(
                4, YT.negate(), W, BigDecimal.ZERO,
                1, new BigDecimal("5"), WAN, BB);
        BigDecimal a = r.get("add");
        assertEquals(0, new BigDecimal("-50000000").compareTo(a),
                "负向应截断到 -上限, 实际=" + a);
    }

    // ================================================================
    // 场景 7: float_value=0 → 不限制
    // ================================================================
    @Test
    public void scenario7_zeroValueNoLimit() {
        BigDecimal a = add(1, 1, BigDecimal.ZERO, WAN);
        assertEquals(0, raw().compareTo(a), "0 应视为不限制, 实际=" + a);
    }

    // ================================================================
    // 场景 8: float_type=0 (不限制) → 即使 float_value 有值也不约束
    // ================================================================
    @Test
    public void scenario8_typeZeroSkips() {
        BigDecimal a = add(1, 0, new BigDecimal("5"), WAN);
        assertEquals(0, raw().compareTo(a),
                "float_type=0 应完全跳过约束, 实际=" + a);
    }

    // ================================================================
    // 场景 9: float_value=null (比例型留空) → 不限制
    // ================================================================
    @Test
    public void scenario9_nullValueNoLimit() {
        BigDecimal a = add(1, 1, null, WAN);
        assertEquals(0, raw().compareTo(a), "null 应视为不限制, 实际=" + a);
    }

    // ================================================================
    // 场景 10: 旧版 4 参重载 (无浮动参数) → 行为与改造前完全一致
    // ================================================================
    @Test
    public void scenario10_legacyOverloadUnchanged() {
        Map<String, BigDecimal> r = BucketMath.computeMonthNewV2(1, YT, W, BigDecimal.ZERO);
        assertEquals(0, raw().compareTo(r.get("add")),
                "旧版重载不应施加任何浮动约束, 实际=" + r.get("add"));
    }

    // ================================================================
    // 场景 11: baseBalance 为负时取绝对值 (缩表节点余额可能为负)
    // ================================================================
    @Test
    public void scenario11_negativeBaseUsesAbs() {
        Map<String, BigDecimal> r = BucketMath.computeMonthNewV2(
                1, YT, W, BigDecimal.ZERO,
                1, new BigDecimal("5"), WAN, BB.negate());
        assertEquals(0, new BigDecimal("50000000").compareTo(r.get("add")),
                "负基数应取绝对值, 实际=" + r.get("add"));
    }
}
