package edu.fzrj.metrics.module.indicator.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.fzrj.metrics.common.datascope.DataScopeService;
import edu.fzrj.metrics.common.error.ErrorCode;
import edu.fzrj.metrics.common.exception.BizException;
import edu.fzrj.metrics.module.indicator.dto.IndicatorDtos;
import edu.fzrj.metrics.module.indicator.dto.IndicatorLinkDtos;
import edu.fzrj.metrics.module.indicator.entity.Indicator;
import edu.fzrj.metrics.module.indicator.entity.IndicatorLink;
import edu.fzrj.metrics.module.indicator.mapper.IndicatorLinkMapper;
import edu.fzrj.metrics.module.indicator.mapper.IndicatorMapper;
import edu.fzrj.metrics.module.plan.entity.Plan;
import edu.fzrj.metrics.module.plan.mapper.PlanMapper;
import edu.fzrj.metrics.module.plan.service.PlanReadScopeService;
import edu.fzrj.metrics.module.submission.entity.Submission;
import edu.fzrj.metrics.module.submission.mapper.SubmissionMapper;
import edu.fzrj.metrics.module.submission.service.ActualRecalcService;
import edu.fzrj.metrics.module.task.entity.Task;
import edu.fzrj.metrics.module.task.entity.TaskCompletionLink;
import edu.fzrj.metrics.module.task.mapper.TaskCompletionLinkMapper;
import edu.fzrj.metrics.module.task.mapper.TaskMapper;
import edu.fzrj.metrics.security.LoginUser;
import edu.fzrj.metrics.security.SecurityUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 跨计划相同任务指标关联：关联指标与主指标同学院的任务标记为镜像任务，不再重复下发/填报，
 * 完成值通过既有 task_completion_link 直接关联同步，不复制填报与审核记录。
 */
@Service
public class IndicatorLinkService {

    private final IndicatorLinkMapper linkMapper;
    private final IndicatorMapper indicatorMapper;
    private final PlanMapper planMapper;
    private final TaskMapper taskMapper;
    private final TaskCompletionLinkMapper completionLinkMapper;
    private final SubmissionMapper submissionMapper;
    private final ActualRecalcService actualRecalcService;
    private final PlanReadScopeService planReadScopeService;
    private final DataScopeService dataScopeService;

    public IndicatorLinkService(IndicatorLinkMapper linkMapper, IndicatorMapper indicatorMapper,
                                PlanMapper planMapper, TaskMapper taskMapper,
                                TaskCompletionLinkMapper completionLinkMapper, SubmissionMapper submissionMapper,
                                ActualRecalcService actualRecalcService,
                                PlanReadScopeService planReadScopeService,
                                DataScopeService dataScopeService) {
        this.linkMapper = linkMapper;
        this.indicatorMapper = indicatorMapper;
        this.planMapper = planMapper;
        this.taskMapper = taskMapper;
        this.completionLinkMapper = completionLinkMapper;
        this.submissionMapper = submissionMapper;
        this.actualRecalcService = actualRecalcService;
        this.planReadScopeService = planReadScopeService;
        this.dataScopeService = dataScopeService;
    }

    @Transactional
    public IndicatorLinkDtos.View create(IndicatorLinkDtos.CreateRequest request) {
        if (Objects.equals(request.getSourceIndicatorId(), request.getLinkedIndicatorId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主指标与关联指标不能相同");
        }
        Indicator source = requireIndicator(request.getSourceIndicatorId());
        Indicator linked = requireIndicator(request.getLinkedIndicatorId());
        if (!"A".equals(source.getLevel()) || !"A".equals(linked.getLevel())) {
            throw new BizException(ErrorCode.LEVEL_INVALID, "只有 A 级指标可以建立跨计划关联");
        }
        if (Objects.equals(source.getPlanId(), linked.getPlanId())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "只能关联不同计划中的指标");
        }
        if (source.getStatCaliber() == null || !source.getStatCaliber().equals(linked.getStatCaliber())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "关联指标的统计口径必须一致");
        }
        if (!linkMapper.selectActiveByIndicatorId(source.getId()).isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "主指标已存在关联关系");
        }
        if (!linkMapper.selectActiveByIndicatorId(linked.getId()).isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该指标已关联其他指标");
        }

        Long userId = SecurityUtils.getUserId();
        String note = request.getSourceNote() == null || request.getSourceNote().isBlank()
                ? "相同任务指标关联，重复学院任务由主指标统一下发" : request.getSourceNote().trim();
        Map<Long, Task> sourceTasksByUnit = tasksOf(source.getPlanId(), source.getId()).stream()
                .filter(task -> task.getUnitId() != null)
                .collect(Collectors.toMap(Task::getUnitId, Function.identity(), (a, b) -> a));
        List<Task> matchedLinkedTasks = new ArrayList<>();
        Map<Long, Task> matchedSourceTasks = new HashMap<>();
        for (Task linkedTask : tasksOf(linked.getPlanId(), linked.getId())) {
            Task sourceTask = linkedTask.getUnitId() == null ? null : sourceTasksByUnit.get(linkedTask.getUnitId());
            if (sourceTask == null) {
                continue;
            }
            if (linkedTask.getLinkedSourceTaskId() != null
                    && !linkedTask.getLinkedSourceTaskId().equals(sourceTask.getId())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "任务 " + linkedTask.getCode() + " 已关联其他主任务");
            }
            matchedLinkedTasks.add(linkedTask);
            matchedSourceTasks.put(linkedTask.getId(), sourceTask);
        }
        if (!matchedLinkedTasks.isEmpty()) {
            Long inFlight = submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
                    .in(Submission::getTaskId, matchedLinkedTasks.stream().map(Task::getId).toList())
                    .eq(Submission::getDeleted, 0L)
                    .ne(Submission::getStatus, "APPROVED"));
            if (inFlight != null && inFlight > 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "关联指标存在未通过的填报，不能建立关联");
            }
        }
        for (Task linkedTask : matchedLinkedTasks) {
            Task sourceTask = matchedSourceTasks.get(linkedTask.getId());
            linkedTask.setLinkedSourceTaskId(sourceTask.getId());
            linkedTask.setUpdatedBy(userId);
            taskMapper.updateById(linkedTask);
            ensureCompletionLink(sourceTask.getId(), linkedTask.getId(), note, userId);
        }

        IndicatorLink link = new IndicatorLink();
        link.setSourcePlanId(source.getPlanId());
        link.setSourceIndicatorId(source.getId());
        link.setLinkedPlanId(linked.getPlanId());
        link.setLinkedIndicatorId(linked.getId());
        link.setSourceNote(note);
        link.setCreatedBy(userId);
        link.setUpdatedBy(userId);
        linkMapper.insert(link);
        return toView(link);
    }

    @Transactional
    public void delete(Long id, IndicatorLinkDtos.DeleteRequest request) {
        IndicatorLink link = linkMapper.selectById(id);
        if (link == null || link.getDeleted() != 0L) {
            throw new BizException(ErrorCode.NOT_FOUND, "指标关联不存在");
        }
        if (request.getVersion() == null || !request.getVersion().equals(link.getVersion())) {
            throw new BizException(ErrorCode.VERSION_CONFLICT,
                    "数据已被他人修改，当前最新版本号：" + link.getVersion());
        }
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "原因必填");
        }
        Long userId = SecurityUtils.getUserId();
        Set<Long> sourceTaskIds = tasksOf(link.getSourcePlanId(), link.getSourceIndicatorId()).stream()
                .map(Task::getId).collect(Collectors.toSet());
        if (!sourceTaskIds.isEmpty()) {
            for (Task task : tasksOf(link.getLinkedPlanId(), link.getLinkedIndicatorId())) {
                if (task.getLinkedSourceTaskId() != null && sourceTaskIds.contains(task.getLinkedSourceTaskId())) {
                    task.setLinkedSourceTaskId(null);
                    task.setUpdatedBy(userId);
                    taskMapper.updateById(task);
                }
            }
        }
        link.setDeleted(link.getId());
        link.setUpdatedBy(userId);
        linkMapper.updateById(link);
    }

    public IndicatorLinkDtos.View view(Long id) {
        IndicatorLink link = linkMapper.selectById(id);
        if (link == null || link.getDeleted() != 0L) {
            return null;
        }
        return toView(link);
    }

    public List<IndicatorLinkDtos.View> list(Long planId, Long indicatorId) {
        List<IndicatorLink> links;
        if (indicatorId != null) {
            Indicator indicator = requireIndicator(indicatorId);
            planReadScopeService.requireVisible(requirePlan(indicator.getPlanId()));
            links = linkMapper.selectActiveByIndicatorId(indicatorId);
        } else if (planId != null) {
            planReadScopeService.requireVisible(requirePlan(planId));
            links = linkMapper.selectActiveByPlanId(planId);
        } else {
            links = linkMapper.selectAllActive();
            LoginUser user = SecurityUtils.getLoginUser();
            if (!dataScopeService.isAllData(user)) {
                Set<Long> visiblePlanIds = planReadScopeService.filterVisiblePlans(planMapper.selectList(
                                new LambdaQueryWrapper<Plan>().eq(Plan::getDeleted, 0L)))
                        .stream().map(Plan::getId).collect(Collectors.toSet());
                links = links.stream()
                        .filter(link -> visiblePlanIds.contains(link.getSourcePlanId())
                                || visiblePlanIds.contains(link.getLinkedPlanId()))
                        .toList();
            }
        }
        return toViews(links);
    }

    public IndicatorLink findActiveByLinkedIndicatorId(Long indicatorId) {
        return indicatorId == null ? null : linkMapper.selectActiveByLinkedIndicatorId(indicatorId);
    }

    public boolean isLinkedIndicator(Long indicatorId) {
        return findActiveByLinkedIndicatorId(indicatorId) != null;
    }

    public boolean hasActiveLink(Long indicatorId) {
        return indicatorId != null && !linkMapper.selectActiveByIndicatorId(indicatorId).isEmpty();
    }

    public IndicatorDtos.LinkRef linkedFrom(Long indicatorId) {
        return linkedFromMap(List.of(indicatorId)).get(indicatorId);
    }

    public Map<Long, IndicatorDtos.LinkRef> linkedFromMap(Collection<Long> indicatorIds) {
        if (indicatorIds == null || indicatorIds.isEmpty()) {
            return Map.of();
        }
        List<IndicatorLink> links = linkMapper.selectActiveByLinkedIndicatorIds(indicatorIds);
        if (links.isEmpty()) {
            return Map.of();
        }
        Map<Long, Plan> plans = plansOf(links.stream().map(IndicatorLink::getSourcePlanId).toList());
        Map<Long, Indicator> indicators = indicatorsOf(links.stream().map(IndicatorLink::getSourceIndicatorId).toList());
        Map<Long, IndicatorDtos.LinkRef> result = new HashMap<>();
        for (IndicatorLink link : links) {
            Plan plan = plans.get(link.getSourcePlanId());
            Indicator indicator = indicators.get(link.getSourceIndicatorId());
            result.put(link.getLinkedIndicatorId(), new IndicatorDtos.LinkRef(link.getId(),
                    link.getSourcePlanId(), plan == null ? null : plan.getName(),
                    link.getSourceIndicatorId(), indicator == null ? null : indicator.getCode(),
                    indicator == null ? null : indicator.getName(), link.getSourceNote()));
        }
        return result;
    }

    private void ensureCompletionLink(Long sourceTaskId, Long linkedTaskId, String note, Long userId) {
        Long taskAId = Math.min(sourceTaskId, linkedTaskId);
        Long taskBId = Math.max(sourceTaskId, linkedTaskId);
        if (completionLinkMapper.selectActivePair(taskAId, taskBId) != null) {
            return;
        }
        TaskCompletionLink completionLink = new TaskCompletionLink();
        completionLink.setTaskAId(taskAId);
        completionLink.setTaskBId(taskBId);
        completionLink.setSourceNote(note);
        completionLink.setCreatedBy(userId);
        completionLink.setUpdatedBy(userId);
        completionLinkMapper.insert(completionLink);
        actualRecalcService.syncExistingProgress(taskAId, taskBId);
    }

    private List<Task> tasksOf(Long planId, Long indicatorId) {
        return taskMapper.selectList(new LambdaQueryWrapper<Task>()
                .eq(Task::getPlanId, planId)
                .eq(Task::getIndicatorId, indicatorId)
                .eq(Task::getDeleted, 0L));
    }

    private Indicator requireIndicator(Long indicatorId) {
        Indicator indicator = indicatorMapper.selectOne(new LambdaQueryWrapper<Indicator>()
                .eq(Indicator::getId, indicatorId)
                .eq(Indicator::getDeleted, 0L));
        if (indicator == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "指标不存在");
        }
        return indicator;
    }

    private Plan requirePlan(Long planId) {
        Plan plan = planMapper.selectOne(new LambdaQueryWrapper<Plan>()
                .eq(Plan::getId, planId)
                .eq(Plan::getDeleted, 0L));
        if (plan == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "计划不存在");
        }
        return plan;
    }

    private Map<Long, Plan> plansOf(Collection<Long> planIds) {
        List<Long> ids = planIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return planMapper.selectList(new LambdaQueryWrapper<Plan>()
                        .in(Plan::getId, ids).eq(Plan::getDeleted, 0L))
                .stream().collect(Collectors.toMap(Plan::getId, Function.identity()));
    }

    private Map<Long, Indicator> indicatorsOf(Collection<Long> indicatorIds) {
        List<Long> ids = indicatorIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return indicatorMapper.selectList(new LambdaQueryWrapper<Indicator>()
                        .in(Indicator::getId, ids).eq(Indicator::getDeleted, 0L))
                .stream().collect(Collectors.toMap(Indicator::getId, Function.identity()));
    }

    private IndicatorLinkDtos.View toView(IndicatorLink link) {
        return toViews(List.of(link)).get(0);
    }

    private List<IndicatorLinkDtos.View> toViews(List<IndicatorLink> links) {
        if (links.isEmpty()) {
            return List.of();
        }
        Map<Long, Plan> plans = plansOf(links.stream()
                .flatMap(link -> java.util.stream.Stream.of(link.getSourcePlanId(), link.getLinkedPlanId()))
                .toList());
        Map<Long, Indicator> indicators = indicatorsOf(links.stream()
                .flatMap(link -> java.util.stream.Stream.of(link.getSourceIndicatorId(), link.getLinkedIndicatorId()))
                .toList());
        List<IndicatorLinkDtos.View> views = new ArrayList<>();
        for (IndicatorLink link : links) {
            Plan sourcePlan = plans.get(link.getSourcePlanId());
            Plan linkedPlan = plans.get(link.getLinkedPlanId());
            Indicator source = indicators.get(link.getSourceIndicatorId());
            Indicator linked = indicators.get(link.getLinkedIndicatorId());
            views.add(new IndicatorLinkDtos.View(link.getId(),
                    link.getSourcePlanId(), sourcePlan == null ? null : sourcePlan.getName(),
                    link.getSourceIndicatorId(), source == null ? null : source.getCode(),
                    source == null ? null : source.getName(),
                    link.getLinkedPlanId(), linkedPlan == null ? null : linkedPlan.getName(),
                    link.getLinkedIndicatorId(), linked == null ? null : linked.getCode(),
                    linked == null ? null : linked.getName(),
                    link.getSourceNote(), link.getVersion()));
        }
        return views;
    }
}
