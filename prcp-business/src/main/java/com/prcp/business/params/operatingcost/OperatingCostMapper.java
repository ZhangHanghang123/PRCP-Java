package com.prcp.business.params.operatingcost;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * <p>Mapper: prcp_operating_cost 表的 SQL 访问层</p>
 *
 * <p>主要 SQL 操作:
 * <ul>
 *   <li>query(...) - 列表查询 (JOIN prcp_coa_scheme 取 scheme_name)</li>
 *   <li>listOptionsRaw - 下拉选项 (UNION ALL: schemes / months)</li>
 *   <li>softDelete - 软删并改写 id (保留删除时点, 允许同月重录)</li>
 * </ul>
 * </p>
 *
 * <p>对位 Python app/routers/operating_cost.py, 默认过滤 is_deleted=0。</p>
 *
 * @author zhanghh
 * @since 2026-12-16
 */
@Mapper
public interface OperatingCostMapper extends BaseMapper<OperatingCostEntity> {

    /**
     * <p>列表查询 (JOIN prcp_coa_scheme 取 scheme_name)</p>
     * <p>对应 Python GET /operating-cost</p>
     *
     * @param schemeCode 方案编码 (可选, GLOBAL=全行通用)
     * @param startMonth 起始月份 yyyy-MM-dd (可选)
     * @param endMonth   结束月份 yyyy-MM-dd (可选)
     * @param keyword    模糊搜索 (方案编码 / 备注)
     * @return 行 Map 列表, 按 period_month DESC 排序, 最多 5000 条
     */
    @Select("""
        SELECT oc.id,
               oc.scheme_id             AS schemeId,
               oc.scheme_code           AS schemeCode,
               oc.period_month          AS periodMonth,
               oc.operating_cost        AS operatingCost,
               oc.operating_cost_ratio  AS operatingCostRatio,
               oc.remark,
               oc.status,
               oc.created_at            AS createdAt,
               oc.updated_at            AS updatedAt,
               s.scheme_name            AS schemeName
        FROM prcp_operating_cost oc
        LEFT JOIN prcp_coa_scheme s ON s.id = oc.scheme_id AND s.is_deleted = 0
        WHERE oc.is_deleted = 0
          AND (#{schemeCode} IS NULL OR oc.scheme_code = #{schemeCode})
          AND (#{startMonth} IS NULL OR oc.period_month >= #{startMonth})
          AND (#{endMonth}   IS NULL OR oc.period_month <= #{endMonth})
          AND (#{keyword}    IS NULL OR oc.scheme_code LIKE CONCAT('%', #{keyword}, '%')
                            OR oc.remark     LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY oc.period_month DESC, oc.scheme_code
        LIMIT 5000
    """)
    List<Map<String, Object>> query(@Param("schemeCode") String schemeCode,
                                    @Param("startMonth") LocalDate startMonth,
                                    @Param("endMonth") LocalDate endMonth,
                                    @Param("keyword") String keyword);

    /**
     * <p>下拉选项: UNION ALL 取方案与已录入月份</p>
     * <ul>
     *   <li>bucket='schemes' - 账户册方案 ACTIVE (GLOBAL 由 Service 补)</li>
     *   <li>bucket='months'  - 已录入月份 (近 120 条)</li>
     * </ul>
     *
     * @return 统一字段格式的合并结果, 用 bucket 区分类型
     */
    @Select("""
        SELECT 'schemes' AS bucket, id, scheme_code AS code, scheme_name AS name, status,
               NULL AS period_month
        FROM prcp_coa_scheme
        WHERE is_deleted = 0 AND status = 'ACTIVE'
        UNION ALL
        SELECT 'months', NULL, NULL, NULL, NULL, period_month
        FROM (
            SELECT DISTINCT period_month
            FROM prcp_operating_cost
            WHERE is_deleted = 0
            ORDER BY period_month DESC
            LIMIT 120
        ) t
    """)
    List<Map<String, Object>> listOptionsRaw();

    /**
     * <p>软删并改写主键 id</p>
     *
     * <p>id 由 {scheme_code}_{YYYYMM} 改写为 {原id}#DEL{微秒时间戳}{3位随机}：
     * <ul>
     *   <li>主键不再阻塞「删后重录同月」</li>
     *   <li>原记录以新 id 留存, 可追溯删除时点</li>
     *   <li>微秒 + 随机数避免同一秒内重复删除产生同 id</li>
     * </ul>
     * 配合唯一键 uk_scheme_month_id(scheme_code, period_month, is_deleted, id),
     * 同一月份可存在多条历史软删记录。</p>
     *
     * @param id  主键
     * @param uid 操作人
     * @return 影响行数
     */
    @Update("""
        UPDATE prcp_operating_cost
        SET id = CONCAT(id, '#DEL',
                        DATE_FORMAT(NOW(6), '%Y%m%d%H%i%s%f'),
                        LPAD(FLOOR(RAND() * 1000), 3, '0')),
            is_deleted = 1,
            updated_by = #{uid}
        WHERE id = #{id} AND is_deleted = 0
    """)
    int softDelete(@Param("id") String id, @Param("uid") Long uid);
}
