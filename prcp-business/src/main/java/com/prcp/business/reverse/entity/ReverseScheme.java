package com.prcp.business.reverse.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 反算方案实体（prcp_reverse_scheme）
 *
 * @author WorkBuddy Agent
 * @date 2026-09-26
 */
@Data
@TableName("prcp_reverse_scheme")
public class ReverseScheme {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String schemeCode;
    private String schemeName;
    private String schemeType;
    private Long coaSchemeId;
    /**
     * <p>关联的新业务模拟方案 ID (prcp_sim_scheme.id, 可空)</p>
     *
     * <p>用于把反算方案挂到某个新业务模拟方案上: 反算结果以该模拟方案的
     * 余额/期限分布为输入, 做目标 KPI 的逆向求解。</p>
     */
    private Long simSchemeId;
    private LocalDate dataDate;
    private Integer horizonMonths;
    private String algorithm;
    private Long modelId;
    private String description;
    private String status;
    private Integer isDeleted;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
