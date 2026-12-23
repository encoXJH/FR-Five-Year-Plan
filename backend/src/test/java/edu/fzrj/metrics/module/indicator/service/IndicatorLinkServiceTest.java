package edu.fzrj.metrics.module.indicator.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import edu.fzrj.metrics.common.datascope.DataScopeService;
import edu.fzrj.metrics.common.exception.BizException;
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
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IndicatorLinkServiceTest {

    @Mock
    private IndicatorLinkMapper linkMapper;
    @Mock
    private IndicatorMapper indicatorMapper;
    @Mock
    private PlanMapper planMapper;
    @Mock
    private TaskMapper taskMapper;
    @Mock
    private TaskCompletionLinkMapper completionLinkMapper;
    @Mock
    private SubmissionMapper submissionMapper;
    @Mock
    private ActualRecalcService actualRecalcService;
    @Mock
    private PlanReadScopeService planReadScopeService;
    @Mock
    private DataScopeService dataScopeService;
    @InjectMocks
    private IndicatorLinkService indicatorLinkService;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Task.class);
        TableInfoHelper.initTableInfo(assistant, Indicator.class);
        TableInfoHelper.initTableInfo(assistant, IndicatorLink.class);
        TableInfoHelper.initTableInfo(assistant, TaskCompletionLink.class);
        TableInfoHelper.initTableInfo(assistant, Submission.class);
        TableInfoHelper.initTableInfo(assistant, Plan.class);
    }

    @BeforeEach
    void login() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginUser(9L, "admin", "管理员", null, List.of("ADMIN"), List.of("system:manage")),
                null, List.of()));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 创建关联时标记同学院镜像任务并建立完成值直接关联() {
        Indicator source = indicator(301L, 1001L, "INCREMENT");
        Indicator linked = indicator(302L, 1002L, "INCREMENT");
        when(indicatorMapper.selectOne(any())).thenReturn(source, linked);
        when(linkMapper.selectActiveByIndicatorId(301L)).thenReturn(List.of());
        when(linkMapper.selectActiveByIndicatorId(302L)).thenReturn(List.of());
        Task sourceTask = task(11L, 1001L, 301L, 501L);
        Task mirrorTask = task(22L, 1002L, 302L, 501L);
        Task extraTask = task(23L, 1002L, 302L, 502L);
        when(taskMapper.selectList(any())).thenReturn(List.of(sourceTask), List.of(mirrorTask, extraTask));
        when(submissionMapper.selectCount(any())).thenReturn(0L);
        when(completionLinkMapper.selectActivePair(11L, 22L)).thenReturn(null);
        doAnswer(invocation -> {
            TaskCompletionLink link = invocation.getArgument(0);
            link.setId(600L);
            link.setVersion(0);
            return 1;
        }).when(completionLinkMapper).insert(any(TaskCompletionLink.class));
        doAnswer(invocation -> {
            IndicatorLink link = invocation.getArgument(0);
            link.setId(700L);
            link.setVersion(0);
            return 1;
        }).when(linkMapper).insert(any(IndicatorLink.class));
        when(planMapper.selectList(any())).thenReturn(List.of(plan(1001L, "任务分配"), plan(1002L, "目标清单")));
        when(indicatorMapper.selectList(any())).thenReturn(List.of(source, linked));

        IndicatorLinkDtos.View result = indicatorLinkService.create(request(301L, 302L));

        assertEquals(700L, result.id());
        assertEquals(301L, result.sourceIndicatorId());
        assertEquals(302L, result.linkedIndicatorId());
        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).updateById(taskCaptor.capture());
        assertEquals(22L, taskCaptor.getValue().getId());
        assertEquals(11L, taskCaptor.getValue().getLinkedSourceTaskId());
        ArgumentCaptor<TaskCompletionLink> linkCaptor = ArgumentCaptor.forClass(TaskCompletionLink.class);
        verify(completionLinkMapper).insert(linkCaptor.capture());
        assertEquals(11L, linkCaptor.getValue().getTaskAId());
        assertEquals(22L, linkCaptor.getValue().getTaskBId());
        verify(actualRecalcService).syncExistingProgress(11L, 22L);
        verify(linkMapper).insert(any(IndicatorLink.class));
    }

    @Test
    void 统计口径不一致或同计划不能创建关联() {
        when(indicatorMapper.selectOne(any())).thenReturn(
                indicator(301L, 1001L, "INCREMENT"), indicator(302L, 1002L, "STOCK"));

        BizException caliberError = assertThrows(BizException.class,
                () -> indicatorLinkService.create(request(301L, 302L)));
        assertEquals(10001, caliberError.getErrorCode().getCode());

        when(indicatorMapper.selectOne(any())).thenReturn(
                indicator(301L, 1001L, "INCREMENT"), indicator(302L, 1001L, "INCREMENT"));
        BizException planError = assertThrows(BizException.class,
                () -> indicatorLinkService.create(request(301L, 302L)));
        assertEquals(10001, planError.getErrorCode().getCode());
        verify(linkMapper, never()).insert(any(IndicatorLink.class));
    }

    @Test
    void 已关联指标不能重复建立关联() {
        when(indicatorMapper.selectOne(any())).thenReturn(
                indicator(301L, 1001L, "INCREMENT"), indicator(302L, 1002L, "INCREMENT"));
        when(linkMapper.selectActiveByIndicatorId(301L)).thenReturn(List.of());
        when(linkMapper.selectActiveByIndicatorId(302L)).thenReturn(List.of(new IndicatorLink()));

        BizException error = assertThrows(BizException.class,
                () -> indicatorLinkService.create(request(301L, 302L)));

        assertEquals(10001, error.getErrorCode().getCode());
        verify(linkMapper, never()).insert(any(IndicatorLink.class));
    }

    @Test
    void 关联指标存在未通过填报时拒绝建立关联() {
        when(indicatorMapper.selectOne(any())).thenReturn(
                indicator(301L, 1001L, "INCREMENT"), indicator(302L, 1002L, "INCREMENT"));
        when(linkMapper.selectActiveByIndicatorId(301L)).thenReturn(List.of());
        when(linkMapper.selectActiveByIndicatorId(302L)).thenReturn(List.of());
        when(taskMapper.selectList(any())).thenReturn(
                List.of(task(11L, 1001L, 301L, 501L)), List.of(task(22L, 1002L, 302L, 501L)));
        when(submissionMapper.selectCount(any())).thenReturn(1L);

        BizException error = assertThrows(BizException.class,
                () -> indicatorLinkService.create(request(301L, 302L)));

        assertEquals(10001, error.getErrorCode().getCode());
        verify(taskMapper, never()).updateById(any(Task.class));
        verify(linkMapper, never()).insert(any(IndicatorLink.class));
    }

    @Test
    void 解除关联时恢复镜像任务为普通任务() {
        IndicatorLink link = new IndicatorLink();
        link.setId(700L);
        link.setSourcePlanId(1001L);
        link.setSourceIndicatorId(301L);
        link.setLinkedPlanId(1002L);
        link.setLinkedIndicatorId(302L);
        link.setVersion(2);
        link.setDeleted(0L);
        when(linkMapper.selectById(700L)).thenReturn(link);
        Task sourceTask = task(11L, 1001L, 301L, 501L);
        Task mirrorTask = task(22L, 1002L, 302L, 501L);
        mirrorTask.setLinkedSourceTaskId(11L);
        Task extraTask = task(23L, 1002L, 302L, 502L);
        when(taskMapper.selectList(any())).thenReturn(List.of(sourceTask), List.of(mirrorTask, extraTask));

        IndicatorLinkDtos.DeleteRequest request = new IndicatorLinkDtos.DeleteRequest();
        request.setVersion(2);
        request.setReason("调整关联范围");
        indicatorLinkService.delete(700L, request);

        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskMapper).updateById(taskCaptor.capture());
        assertNull(taskCaptor.getValue().getLinkedSourceTaskId());
        assertEquals(22L, taskCaptor.getValue().getId());
        ArgumentCaptor<IndicatorLink> linkCaptor = ArgumentCaptor.forClass(IndicatorLink.class);
        verify(linkMapper).updateById(linkCaptor.capture());
        assertEquals(700L, linkCaptor.getValue().getDeleted());
    }

    private IndicatorLinkDtos.CreateRequest request(Long sourceId, Long linkedId) {
        IndicatorLinkDtos.CreateRequest request = new IndicatorLinkDtos.CreateRequest();
        request.setSourceIndicatorId(sourceId);
        request.setLinkedIndicatorId(linkedId);
        return request;
    }

    private Indicator indicator(Long id, Long planId, String caliber) {
        Indicator indicator = new Indicator();
        indicator.setId(id);
        indicator.setPlanId(planId);
        indicator.setLevel("A");
        indicator.setCode("A" + id);
        indicator.setName("指标" + id);
        indicator.setStatCaliber(caliber);
        indicator.setDeleted(0L);
        return indicator;
    }

    private Plan plan(Long id, String name) {
        Plan plan = new Plan();
        plan.setId(id);
        plan.setName(name);
        plan.setDeleted(0L);
        return plan;
    }

    private Task task(Long id, Long planId, Long indicatorId, Long unitId) {
        Task task = new Task();
        task.setId(id);
        task.setPlanId(planId);
        task.setIndicatorId(indicatorId);
        task.setUnitId(unitId);
        task.setCode("T" + id);
        task.setStatus("DISTRIBUTED");
        task.setIsHistorical(false);
        task.setVersion(0);
        task.setDeleted(0L);
        return task;
    }
}
