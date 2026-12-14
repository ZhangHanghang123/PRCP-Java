package com.prcp.business.esg.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 原始曲线值（中债国债即期曲线，曲线日 + 数据源 + 期限维度）
 * 对齐 Python prcp_esg_curve_point 表
 */
@Data
@TableName("prcp_esg_curve_point")
public class EsgCurvePoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    @JsonAlias({"curve_date"})
    private LocalDate curveDate;

    private String source;       // CNYBOND (中债国债即期曲线)

    /** 曲线口径: SPOT=即期点值 */
    private String curveType;
    /** 期限(月), SPOT 口径有效 */
    private Integer tenorMonths;
    /** 即期收益率(%), SPOT 口径有效 */
    private BigDecimal spotPercent;
    /** 报价口径声明 */
    private String quoteConvention;

    @JsonAlias({"raw_data_json"})
    private String rawDataJson;

    private String description;

    @JsonAlias({"is_deleted"})
    private Integer isDeleted;

    @JsonAlias({"created_by"})
    private Long createdBy;

    @JsonAlias({"updated_by"})
    private Long updatedBy;

    @JsonAlias({"created_at"})
    private LocalDateTime createdAt;

    @JsonAlias({"updated_at"})
    private LocalDateTime updatedAt;
}