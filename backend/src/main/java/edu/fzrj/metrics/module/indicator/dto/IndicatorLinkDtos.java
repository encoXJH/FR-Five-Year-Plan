package edu.fzrj.metrics.module.indicator.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

public final class IndicatorLinkDtos {

    private IndicatorLinkDtos() {
    }

    @Data
    public static class CreateRequest {
        @NotNull(message = "主指标必填")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long sourceIndicatorId;

        @NotNull(message = "关联指标必填")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long linkedIndicatorId;

        @Size(max = 500, message = "关联来源说明不能超过 500 字")
        private String sourceNote;
    }

    @Data
    public static class DeleteRequest {
        @NotNull(message = "缺少 version（乐观锁版本号）")
        private Integer version;

        @NotBlank(message = "原因必填")
        @Size(max = 500, message = "原因不能超过 500 字")
        private String reason;
    }

    public record View(
            @JsonSerialize(using = ToStringSerializer.class) Long id,
            @JsonSerialize(using = ToStringSerializer.class) Long sourcePlanId,
            String sourcePlanName,
            @JsonSerialize(using = ToStringSerializer.class) Long sourceIndicatorId,
            String sourceIndicatorCode,
            String sourceIndicatorName,
            @JsonSerialize(using = ToStringSerializer.class) Long linkedPlanId,
            String linkedPlanName,
            @JsonSerialize(using = ToStringSerializer.class) Long linkedIndicatorId,
            String linkedIndicatorCode,
            String linkedIndicatorName,
            String sourceNote,
            Integer version) {
    }
}
