package edu.fzrj.metrics.module.indicator.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 跨计划相同任务指标关联：主指标承载任务与填报，关联指标不再重复下发相同学院任务。
 */
@Data
@TableName("indicator_link")
public class IndicatorLink {

    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sourcePlanId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sourceIndicatorId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long linkedPlanId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long linkedIndicatorId;

    private String sourceNote;

    @Version
    private Integer version;

    private LocalDateTime createdAt;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long createdBy;

    private LocalDateTime updatedAt;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long updatedBy;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long deleted;
}
