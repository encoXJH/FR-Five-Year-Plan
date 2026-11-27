package edu.fzrj.metrics.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.fzrj.metrics.common.audit.AuditLog;
import edu.fzrj.metrics.common.error.ErrorCode;
import edu.fzrj.metrics.common.exception.BizException;
import edu.fzrj.metrics.common.audit.AuditLogAspect;
import edu.fzrj.metrics.module.audit.mapper.AuditLogMapper;
import edu.fzrj.metrics.module.system.dto.SystemDtos;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.RequestBody;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditLogAspectTest {

    @Test
    void 变更前快照在业务执行前捕获() throws Throwable {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TransactionStatus transactionStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        AuditLogAspect aspect = new AuditLogAspect(mapper, new ObjectMapper(), transactionManager);
        AuditTarget target = new AuditTarget();
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        AuditLog annotation = AuditTarget.class.getMethod("execute").getAnnotation(AuditLog.class);

        when(joinPoint.getTarget()).thenReturn(target);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[0]);
        when(signature.getMethod()).thenReturn(AuditTarget.class.getMethod("execute"));
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            target.state = "after";
            return target.snapshot();
        });

        Object result = aspect.around(joinPoint, annotation);

        assertEquals("after", ((Map<?, ?>) result).get("value"));
        ArgumentCaptor<edu.fzrj.metrics.module.audit.entity.AuditLog> captor =
                ArgumentCaptor.forClass(edu.fzrj.metrics.module.audit.entity.AuditLog.class);
        verify(mapper).insert(captor.capture());
        assertEquals("before", new ObjectMapper().readValue(
                captor.getValue().getBeforeJson(), Map.class).get("value"));
        assertEquals("after", new ObjectMapper().readValue(
                captor.getValue().getAfterJson(), Map.class).get("value"));
        assertEquals(1L, captor.getValue().getResourceId());
        assertEquals("[7,8]", captor.getValue().getStakeholderIds());
        assertEquals("SUCCESS", captor.getValue().getResult());
        verify(transactionManager).commit(transactionStatus);
    }

    @Test
    void 返回值携带的变更前快照在业务执行后读取() throws Throwable {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TransactionStatus transactionStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        AuditLogAspect aspect = new AuditLogAspect(mapper, new ObjectMapper(), transactionManager);
        ReturnedSnapshotTarget target = new ReturnedSnapshotTarget();
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        AuditLog annotation = ReturnedSnapshotTarget.class.getMethod("execute").getAnnotation(AuditLog.class);
        SystemDtos.SettingListView result = new SystemDtos.SettingListView(
                java.util.List.of(), Map.of("value", "before"), Map.of("value", "after"));

        when(joinPoint.getTarget()).thenReturn(target);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[0]);
        when(signature.getMethod()).thenReturn(ReturnedSnapshotTarget.class.getMethod("execute"));
        when(joinPoint.proceed()).thenReturn(result);

        aspect.around(joinPoint, annotation);

        ArgumentCaptor<edu.fzrj.metrics.module.audit.entity.AuditLog> captor =
                ArgumentCaptor.forClass(edu.fzrj.metrics.module.audit.entity.AuditLog.class);
        verify(mapper).insert(captor.capture());
        assertEquals("before", new ObjectMapper().readValue(
                captor.getValue().getBeforeJson(), Map.class).get("value"));
        assertEquals("after", new ObjectMapper().readValue(
                captor.getValue().getAfterJson(), Map.class).get("value"));
    }

    @Test
    void 失败时独立事务记录FAILED并原样抛出异常() throws Throwable {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        AuditLogAspect aspect = new AuditLogAspect(mapper, new ObjectMapper(), transactionManager);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        AuditLog annotation = FailingTarget.class.getMethod("execute").getAnnotation(AuditLog.class);

        when(joinPoint.getTarget()).thenReturn(new FailingTarget());
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[0]);
        when(signature.getMethod()).thenReturn(FailingTarget.class.getMethod("execute"));
        when(joinPoint.proceed()).thenThrow(new BizException(ErrorCode.PARAM_INVALID, "手机号已存在"));

        BizException thrown = assertThrows(BizException.class, () -> aspect.around(joinPoint, annotation));
        assertEquals("手机号已存在", thrown.getMessage());
        ArgumentCaptor<edu.fzrj.metrics.module.audit.entity.AuditLog> captor =
                ArgumentCaptor.forClass(edu.fzrj.metrics.module.audit.entity.AuditLog.class);
        verify(mapper).insert(captor.capture());
        assertEquals("FAILED", captor.getValue().getResult());
        assertEquals("手机号已存在", captor.getValue().getErrorMessage());
    }

    @Test
    void 无快照时兜底记录请求体并脱敏() throws Throwable {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        AuditLogAspect aspect = new AuditLogAspect(mapper, new ObjectMapper(), transactionManager);
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        AuditLog annotation = BodyTarget.class.getMethod("create", Map.class).getAnnotation(AuditLog.class);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "张三");
        body.put("roles", java.util.List.of("UNIT_OWNER"));
        body.put("initialPassword", "secret123");
        body.put("phone", "13812345678");

        when(joinPoint.getTarget()).thenReturn(new BodyTarget());
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getArgs()).thenReturn(new Object[]{body});
        when(signature.getMethod()).thenReturn(BodyTarget.class.getMethod("create", Map.class));
        when(joinPoint.proceed()).thenReturn(new CreatedView());

        aspect.around(joinPoint, annotation);

        ArgumentCaptor<edu.fzrj.metrics.module.audit.entity.AuditLog> captor =
                ArgumentCaptor.forClass(edu.fzrj.metrics.module.audit.entity.AuditLog.class);
        verify(mapper).insert(captor.capture());
        String after = captor.getValue().getAfterJson();
        assertTrue(after.contains("张三"));
        assertTrue(after.contains("UNIT_OWNER"));
        assertTrue(after.contains("138****5678"));
        assertTrue(!after.contains("initialPassword"));
        assertEquals("SUCCESS", captor.getValue().getResult());
        assertEquals(5L, captor.getValue().getResourceId());
    }

    static class FailingTarget {
        @AuditLog(action = "CREATE", resourceType = "user", resourceId = "#result.id")
        public Object execute() {
            return null;
        }
    }

    static class BodyTarget {
        @AuditLog(action = "CREATE", resourceType = "user", resourceId = "#result.id")
        public Object create(@RequestBody Map<String, Object> request) {
            return null;
        }
    }

    static class CreatedView {
        public Long getId() {
            return 5L;
        }
    }

    static class ReturnedSnapshotTarget {
        @AuditLog(action = "UPDATE", resourceType = "setting",
                before = "#result.auditBefore", after = "#result.auditAfter")
        public Object execute() {
            return null;
        }
    }

    static class AuditTarget {
        private String state = "before";

        @AuditLog(action = "UPDATE", resourceType = "indicator", resourceId = "1",
                before = "snapshot()", after = "#result")
        public Object execute() {
            return null;
        }

        public Map<String, Object> snapshot() {
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("value", state);
            snapshot.put("owner", Map.of("id", 7L, "name", "负责人"));
            snapshot.put("applicantId", 8L);
            return snapshot;
        }
    }
}
