package com.prcp.business.params.operatingcost;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * <p>实体类: 映射数据库表 prcp_operating_cost</p>
 *
 * <p>字段说明:
 * <ul>
 *   <li>id - 主键 {scheme_code}_{YYYYMM}, 例 GLOBAL_202601</li>
 *   <li>schemeId / schemeCode - 方案 ID 与编码 (scheme_code='GLOBAL' 表示全行通用)</li>
 *   <li>periodMonth - 月份 (前端输入, 非持久化) / periodMonthDate - 月份 (落库, 当月 1 号)</li>
 *   <li>operatingCost - 运营成本值 (元/月)</li>
 *   <li>operatingCostRatio - 运营成本比例 (小数, 0.05 = 5%)</li>
 *   <li>isDeleted - 软删除标记</li>
 * </ul>
 * </p>
 *
 * <p>对位 Python 版 PRCP app/routers/operating_cost.py, 两版共用 prcp_db 同一张表,
 * 主键规则、软删策略、月份归一化口径完全一致。</p>
 *
 * @author zhanghh
 * @since 2026-12-16
 */
@Data
@TableName("prcp_operating_cost")
public class OperatingCostEntity {

    /** 主键：{scheme_code}_{YYYYMM}；软删时改写为 {原id}#DEL{微秒}{随机} */
    @TableId(type = IdType.INPUT)
    private String id;

    @TableField("scheme_id")
    private Long schemeId;

    @TableField("scheme_code")
    private String schemeCode;

    /**
     * 月份（前端输入，允许 yyyy-MM / yyyy-MM-dd / yyyyMM）
     * <p>非持久化字段：由 Service 归一化后写入 periodMonthDate。</p>
     */
    @TableField(exist = false)
    private String periodMonth;

    /** 月份（当月 1 号，落库字段） */
    @TableField("period_month")
    private LocalDate periodMonthDate;

    /** 运营成本值（元/月） */
    @TableField("operating_cost")
    private BigDecimal operatingCost;

    /** 运营成本比例（小数，0.05 = 5%） */
    @TableField("operating_cost_ratio")
    private BigDecimal operatingCostRatio;

    private String remark;

    private String status;

    @TableField("is_deleted")
    private Integer isDeleted;

    @TableField("created_by")
    private Long createdBy;

    @TableField("updated_by")
    private Long updatedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
