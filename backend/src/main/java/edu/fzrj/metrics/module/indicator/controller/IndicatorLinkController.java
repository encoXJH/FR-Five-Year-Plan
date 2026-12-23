package edu.fzrj.metrics.module.indicator.controller;

import edu.fzrj.metrics.common.audit.AuditLog;
import edu.fzrj.metrics.common.idempotent.Idempotent;
import edu.fzrj.metrics.module.indicator.dto.IndicatorLinkDtos;
import edu.fzrj.metrics.module.indicator.service.IndicatorLinkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "指标关联")
@RestController
@RequestMapping("/api/v1/indicator-links")
public class IndicatorLinkController {

    private final IndicatorLinkService indicatorLinkService;

    public IndicatorLinkController(IndicatorLinkService indicatorLinkService) {
        this.indicatorLinkService = indicatorLinkService;
    }

    @Operation(summary = "指标关联列表",
            description = "可按 planId 或 indicatorId 过滤；无参数时返回当前账号可见计划的关联；按计划数据范围校验")
    @GetMapping
    public List<IndicatorLinkDtos.View> list(@RequestParam(required = false) Long planId,
                                             @RequestParam(required = false) Long indicatorId) {
        return indicatorLinkService.list(planId, indicatorId);
    }

    @Operation(summary = "创建跨计划指标关联",
            description = "权限：system:manage；必须带 Idempotency-Key；主指标与关联指标须为不同计划、统计口径一致的 A 级指标；"
                    + "同执行单元任务自动标记为镜像任务，不再重复下发与填报，并建立完成值直接关联")
    @PostMapping
    @PreAuthorize("hasAuthority('system:manage')")
    @Idempotent
    @AuditLog(action = "CREATE", resourceType = "indicator_link", resourceId = "#result.id", after = "#result")
    public IndicatorLinkDtos.View create(@Valid @RequestBody IndicatorLinkDtos.CreateRequest request) {
        return indicatorLinkService.create(request);
    }

    @Operation(summary = "解除跨计划指标关联",
            description = "权限：system:manage；必须带 reason 与 version（冲突 10005）；解除后镜像任务恢复为普通任务")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "DELETE", resourceType = "indicator_link", resourceId = "#id", reason = "#request.reason",
            before = "linkView(#id)")
    public void delete(@PathVariable Long id, @Valid @RequestBody IndicatorLinkDtos.DeleteRequest request) {
        indicatorLinkService.delete(id, request);
    }

    public IndicatorLinkDtos.View linkView(Long id) {
        return indicatorLinkService.view(id);
    }
}
