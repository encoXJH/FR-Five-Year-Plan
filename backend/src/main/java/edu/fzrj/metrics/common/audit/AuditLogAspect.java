package edu.fzrj.metrics.common.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.fzrj.metrics.common.exception.BizException;
import edu.fzrj.metrics.common.web.RequestIdFilter;
import edu.fzrj.metrics.module.audit.mapper.AuditLogMapper;
import edu.fzrj.metrics.security.LoginUser;
import edu.fzrj.metrics.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.MDC;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Parameter;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 审计切面：@AuditLog 方法执行成功后写 audit_log（只追加，库层触发器禁改删）。
 * 审计写入失败不影响主业务；带快照的操作在同一事务内完成 before、业务写入和 after。
 */
@Slf4j
@Aspect
@Component
public class AuditLogAspect {

    private static final Set<String> USER_REFERENCE_FIELDS = Set.of(
            "owner", "owners", "applicant", "expectedApprover", "decidedBy", "submittedBy", "reviewer");
    private static final Set<String> USER_ID_FIELDS = Set.of("ownerId", "applicantId");
    private static final Set<String> NO_FALLBACK_ACTIONS = Set.of("LOGIN", "EXPORT", "FILE_DOWNLOAD", "FILE_PREVIEW");
    private static final Pattern SECRET_KEY = Pattern.compile("(?i)(password|passwd|secret|token|captcha|verification)");
    private static final Pattern PHONE_KEY = Pattern.compile("(?i)(phone|mobile)");
    private static final int FALLBACK_MAX_LENGTH = 4000;

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate failureTransactionTemplate;
    private final ExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();

    public AuditLogAspect(AuditLogMapper auditLogMapper, ObjectMapper objectMapper,
                          PlatformTransactionManager transactionManager) {
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        // 失败日志独立事务：业务回滚时审计仍留痕
        TransactionTemplate failureTemplate = new TransactionTemplate(transactionManager);
        failureTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.failureTransactionTemplate = failureTemplate;
    }

    @Around("@annotation(auditLogAnn)")
    public Object around(ProceedingJoinPoint joinPoint, AuditLog auditLogAnn) throws Throwable {
        if (auditLogAnn.before().isBlank() && auditLogAnn.after().isBlank()) {
            return doAround(joinPoint, auditLogAnn);
        }
        try {
            return transactionTemplate.execute(status -> {
                try {
                    return doAround(joinPoint, auditLogAnn);
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Throwable e) {
                    throw new AuditedInvocationException(e);
                }
            });
        } catch (AuditedInvocationException e) {
            throw e.getCause();
        }
    }

    private Object doAround(ProceedingJoinPoint joinPoint, AuditLog auditLogAnn) throws Throwable {
        EvaluationContext context = spelContext(joinPoint);
        Object beforeValue = null;
        boolean deferredBefore = auditLogAnn.before().contains("#result");
        try {
            if (!auditLogAnn.before().isBlank() && !deferredBefore) {
                beforeValue = parser.parseExpression(auditLogAnn.before()).getValue(context);
            }
        } catch (Exception e) {
            log.error("审计变更前快照读取失败", e);
        }
        Object result;
        try {
            result = joinPoint.proceed();
        } catch (Throwable failure) {
            final Object failureSnapshot = beforeValue;
            try {
                failureTransactionTemplate.executeWithoutResult(status ->
                        writeLog(joinPoint, auditLogAnn, null, context, failureSnapshot, failure));
            } catch (Exception e) {
                log.error("审计失败日志写入失败", e);
            }
            throw failure;
        }
        if (deferredBefore) {
            ((StandardEvaluationContext) context).setVariable("result", result);
            try {
                beforeValue = parser.parseExpression(auditLogAnn.before()).getValue(context);
            } catch (Exception e) {
                log.error("审计返回值中的变更前快照读取失败", e);
            }
        }
        try {
            writeLog(joinPoint, auditLogAnn, result, context, beforeValue, null);
        } catch (Exception e) {
            log.error("审计日志写入失败", e);
        }
        return result;
    }

    private void writeLog(ProceedingJoinPoint joinPoint, AuditLog ann, Object result,
                          EvaluationContext context, Object beforeValue, Throwable failure) {
        edu.fzrj.metrics.module.audit.entity.AuditLog entity =
                new edu.fzrj.metrics.module.audit.entity.AuditLog();
        entity.setOccurredAt(LocalDateTime.now());
        entity.setAction(ann.action());
        entity.setResourceType(ann.resourceType());
        entity.setResult(failure == null ? "SUCCESS" : "FAILED");
        if (failure != null) {
            entity.setErrorMessage(errorMessageOf(failure));
        }

        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (loginUser != null) {
            entity.setOperatorId(loginUser.getUserId());
            entity.setOperatorName(loginUser.getName());
            entity.setUnitId(loginUser.getUnitId());
            try {
                entity.setRoles(objectMapper.writeValueAsString(loginUser.getRoles()));
            } catch (Exception ignored) {
            }
        }

        // #result 暴露方法返回值，供创建类动作取 resourceId（如 resourceId = "#result.id"）
        ((StandardEvaluationContext) context).setVariable("result", result);
        ((StandardEvaluationContext) context).setVariable("before", beforeValue);
        if (!ann.resourceId().isBlank()) {
            try {
                Object resourceId = parser.parseExpression(ann.resourceId()).getValue(context);
                if (resourceId instanceof Number number) {
                    entity.setResourceId(number.longValue());
                } else if (resourceId != null) {
                    entity.setResourceCode(String.valueOf(resourceId));
                }
            } catch (Exception e) {
                log.warn("审计资源 ID 读取失败：{}", ann.resourceId());
            }
        }
        if (!ann.reason().isBlank()) {
            try {
                Object reason = parser.parseExpression(ann.reason()).getValue(context);
                entity.setReason(reason == null ? null : String.valueOf(reason));
            } catch (Exception e) {
                log.warn("审计原因读取失败：{}", ann.reason());
            }
        }
        Object afterValue = null;
        if (!ann.before().isBlank()) {
            entity.setBeforeJson(toJson(beforeValue));
        }
        if (failure == null && !ann.after().isBlank()) {
            try {
                afterValue = parser.parseExpression(ann.after()).getValue(context);
                entity.setAfterJson(toJson(afterValue));
            } catch (Exception e) {
                log.error("审计变更后快照读取失败", e);
            }
        }
        // 未配置快照时兜底记录请求体（脱敏），让详情能展示「做了什么」
        if (entity.getBeforeJson() == null && entity.getAfterJson() == null
                && !NO_FALLBACK_ACTIONS.contains(ann.action())) {
            entity.setAfterJson(requestBodySnapshot(joinPoint));
        }
        entity.setStakeholderIds(toJson(stakeholderIds(beforeValue, afterValue != null ? afterValue : result)));

        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            entity.setClientType(request.getHeader("X-Client-Type"));
            entity.setUserAgent(request.getHeader("User-Agent"));
            String xff = request.getHeader("X-Forwarded-For");
            entity.setIp(xff != null && !xff.isBlank() ? xff.split(",")[0].trim() : request.getRemoteAddr());
        }
        entity.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));

        auditLogMapper.insert(entity);
    }

    private EvaluationContext spelContext(ProceedingJoinPoint joinPoint) {
        StandardEvaluationContext context = new StandardEvaluationContext(joinPoint.getTarget());
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String[] paramNames = nameDiscoverer.getParameterNames(signature.getMethod());
        Object[] args = joinPoint.getArgs();
        if (paramNames != null) {
            for (int i = 0; i < paramNames.length; i++) {
                context.setVariable(paramNames[i], args[i]);
            }
        }
        return context;
    }

    private Set<Long> stakeholderIds(Object... values) {
        Set<Long> ids = new LinkedHashSet<>();
        for (Object value : values) {
            if (value != null) {
                collectStakeholderIds(objectMapper.valueToTree(value), null, ids);
            }
        }
        return ids;
    }

    private void collectStakeholderIds(JsonNode node, String fieldName, Set<Long> ids) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                collectStakeholderIds(item, fieldName, ids);
            }
            return;
        }
        if (!node.isObject()) {
            return;
        }
        if (fieldName != null && USER_REFERENCE_FIELDS.contains(fieldName)) {
            addUserId(node.get("id"), ids);
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (USER_ID_FIELDS.contains(field.getKey())) {
                addUserId(field.getValue(), ids);
            } else {
                collectStakeholderIds(field.getValue(), field.getKey(), ids);
            }
        }
    }

    private void addUserId(JsonNode value, Set<Long> ids) {
        if (value == null || !value.isValueNode() || value.asText().isBlank()) {
            return;
        }
        try {
            ids.add(Long.valueOf(value.asText()));
        } catch (NumberFormatException ignored) {
            log.warn("忽略无法解析的审计干系人 ID：{}", value.asText());
        }
    }

    private static class AuditedInvocationException extends RuntimeException {
        private AuditedInvocationException(Throwable cause) {
            super(cause);
        }
    }

    /** 对象 → JSON 字符串；统一脱敏密码 / 验证码 / 手机号（API 约定第 10 章）；序列化失败时降级为原文 */
    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode node = value instanceof String s ? objectMapper.readTree(s) : objectMapper.valueToTree(value);
            return objectMapper.writeValueAsString(sanitize(node));
        } catch (Exception e) {
            return value instanceof String s ? s : String.valueOf(value);
        }
    }

    /** 请求体兜底快照：只取 @RequestBody 参数；过长或脱敏后为空则不记录 */
    private String requestBodySnapshot(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Parameter[] parameters = signature.getMethod().getParameters();
        Object[] args = joinPoint.getArgs();
        for (int i = 0; i < parameters.length && i < args.length; i++) {
            if (args[i] != null && parameters[i].isAnnotationPresent(RequestBody.class)) {
                String json = toJson(args[i]);
                return json == null || json.length() > FALLBACK_MAX_LENGTH || "{}".equals(json) ? null : json;
            }
        }
        return null;
    }

    private JsonNode sanitize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                sanitize(item);
            }
            return node;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            List<String> removals = new ArrayList<>();
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                String key = field.getKey();
                if (SECRET_KEY.matcher(key).find()) {
                    removals.add(key);
                } else if (PHONE_KEY.matcher(key).find() && field.getValue().isTextual()) {
                    object.put(key, maskPhone(field.getValue().asText()));
                } else {
                    sanitize(field.getValue());
                }
            }
            removals.forEach(object::remove);
        }
        return node;
    }

    private static String maskPhone(String value) {
        String text = value.trim();
        return text.length() >= 7 ? text.substring(0, 3) + "****" + text.substring(text.length() - 4) : "****";
    }

    private static String errorMessageOf(Throwable failure) {
        String message = failure instanceof BizException ? failure.getMessage()
                : "系统异常（" + failure.getClass().getSimpleName() + "）";
        if (message == null || message.isBlank()) {
            message = "系统异常";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
