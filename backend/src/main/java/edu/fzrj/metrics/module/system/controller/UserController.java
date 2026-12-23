package edu.fzrj.metrics.module.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import edu.fzrj.metrics.common.api.PageResult;
import edu.fzrj.metrics.common.audit.AuditLog;
import edu.fzrj.metrics.common.idempotent.Idempotent;
import edu.fzrj.metrics.module.system.dto.SystemDtos;
import edu.fzrj.metrics.module.system.entity.SysUser;
import edu.fzrj.metrics.module.system.mapper.SysUserMapper;
import edu.fzrj.metrics.module.system.service.UserAdminService;
import edu.fzrj.metrics.module.system.service.UserDeletionService;
import edu.fzrj.metrics.module.system.service.UserImportService;
import edu.fzrj.metrics.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 用户（API 约定 15.10）：options 已登录即可；新增为 user:create；
 * 列表为 system:manage；修改 / 停用 / 删除 / 角色 / 重置密码仅 ADMIN
 */
@Tag(name = "用户")
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SysUserMapper sysUserMapper;
    private final UserAdminService userAdminService;
    private final UserDeletionService userDeletionService;
    private final UserImportService userImportService;

    public UserController(SysUserMapper sysUserMapper, UserAdminService userAdminService,
                          UserDeletionService userDeletionService, UserImportService userImportService) {
        this.sysUserMapper = sysUserMapper;
        this.userAdminService = userAdminService;
        this.userDeletionService = userDeletionService;
        this.userImportService = userImportService;
    }

    @Operation(summary = "用户选项（负责人选择等轻量场景，已登录即可）")
    @GetMapping("/options")
    public List<OptionItem> options() {
        return sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getDeleted, 0L)
                        .eq(SysUser::getIsEnabled, true)
                        .eq(!SecurityUtils.hasRole("ADMIN"), SysUser::getDirectoryVisible, true)
                        .orderByAsc(SysUser::getId))
                .stream()
                .map(u -> new OptionItem(u.getId(), u.getName(), u.getUsername()))
                .toList();
    }

    @Operation(summary = "用户列表",
            description = "权限：system:manage 或 user:create；全校只读人员目录；过滤：unitId / role / keyword（登录名、姓名）/ isEnabled；手机号脱敏返回")
    @GetMapping
    @PreAuthorize("hasAnyAuthority('system:manage', 'user:create')")
    public PageResult<SystemDtos.UserItem> page(@ModelAttribute SystemDtos.UserQuery query) {
        return userAdminService.page(query);
    }

    @Operation(summary = "新增用户",
            description = "权限：user:create；初始密码 8–64 位；roles 至少一个并按创建人角色矩阵校验；登录名唯一")
    @PostMapping
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "CREATE", resourceType = "user", resourceId = "#result.id",
            after = "{'name': #result.name, 'roles': #result.roles, 'unitName': #result.unitName, 'isEnabled': #result.isEnabled}")
    public SystemDtos.UserItem create(@Valid @RequestBody SystemDtos.UserCreateRequest request) {
        return userAdminService.create(request);
    }

    @Operation(summary = "下载用户 Excel 导入模板",
            description = "权限：user:create；模板含填写说明、当前可创建角色和动态单元字典；全部输入列按文本格式；记录 FILE_DOWNLOAD 审计")
    @GetMapping("/import-template")
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "FILE_DOWNLOAD", resourceType = "user", resourceId = "'import-template'")
    public ResponseEntity<byte[]> importTemplate() {
        String filename = URLEncoder.encode("用户导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(XLSX_MEDIA_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .body(userImportService.buildImportTemplate());
    }

    @Operation(summary = "上传用户 Excel 导入预览",
            description = "权限：user:create；仅支持 .xlsx 且不超过 10MB，最多 200 个非空数据行；"
                    + "返回独立 30 分钟预览批次及逐行错误，预检不保存密码；格式错误 80001，超限 80002")
    @PostMapping("/import-preview")
    @PreAuthorize("hasAuthority('user:create')")
    public SystemDtos.UserImportPreviewResponse importPreview(@RequestParam("file") MultipartFile file) {
        return userImportService.preview(file);
    }

    @Operation(summary = "确认用户 Excel 导入",
            description = "权限：user:create；必须带 Idempotency-Key；请求 { importId, initialPassword }，统一密码 8–64 位；"
                    + "预检有错返回 10001，跨创建人返回 20005，批次不存在或过期返回 10003；整批成功或回滚；IMPORT 审计不记录密码")
    @PostMapping("/import-confirm")
    @PreAuthorize("hasAuthority('user:create')")
    @Idempotent
    @AuditLog(action = "IMPORT", resourceType = "user", resourceId = "#request.importId", after = "#result")
    public SystemDtos.UserImportConfirmResponse importConfirm(
            @Valid @RequestBody SystemDtos.UserImportConfirmRequest request) {
        return userImportService.confirm(request.getImportId(), request.getInitialPassword());
    }

    @Operation(summary = "本学院干事列表",
            description = "权限：user:create，且当前用户必须为 UNIT_OWNER；仅返回本人当前学院关联的纯 STAFF 账号；"
                    + "过滤：unitId / keyword（登录名、姓名）/ isEnabled；手机号脱敏返回")
    @GetMapping("/staff")
    @PreAuthorize("hasAuthority('user:create')")
    public PageResult<SystemDtos.UserItem> staffPage(@ModelAttribute SystemDtos.StaffQuery query) {
        return userAdminService.staffPage(query);
    }

    @Operation(summary = "修改或停用学院自管账号",
            description = "权限：user:create，且当前用户必须为 UNIT_OWNER；目标须为同学院纯 STAFF（归属本学院任意负责人即可）或本人创建且同学院的 UNIT_OWNER；"
                    + "可改 name / phone / unitId / isEnabled / role；unitId 必须属于本人学院；role 变化时必须填写 reason，"
                    + "资料与角色在同一事务保存并复用互转业务阻断；未改角色时保留原归属；必须带 version，停用时吊销 refreshToken")
    @PatchMapping("/staff/{userId}")
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "UPDATE", resourceType = "user", resourceId = "#userId",
            reason = "#body.path('reason').asText(null)")
    public SystemDtos.UserItem patchStaff(@PathVariable Long userId, @RequestBody JsonNode body) {
        return userDeletionService.patchManaged(userId, body);
    }

    @Operation(summary = "重置学院自管账号密码",
            description = "权限：user:create，且当前用户必须为 UNIT_OWNER；目标须为同学院纯 STAFF（归属本学院任意负责人即可）或本人创建且同学院的 UNIT_OWNER；"
                    + "新密码 8–64 位并必须带 version；重置后清除登录锁定并吊销全部 refreshToken")
    @PostMapping("/staff/{userId}/password-reset")
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "UPDATE", resourceType = "user", resourceId = "#userId")
    public void resetStaffPassword(@PathVariable Long userId,
                                   @Valid @RequestBody SystemDtos.StaffPasswordResetRequest request) {
        userAdminService.resetStaffPassword(userId, request);
    }

    @Operation(summary = "转换学院自管账号角色（敏感操作）",
            description = "权限：user:create，且当前用户必须为 UNIT_OWNER；仅限同学院纯 STAFF（归属本学院任意负责人即可）与本人创建且同学院的 UNIT_OWNER 互转；"
                    + "非 ADMIN 负责人只能将 UNIT_OWNER 转为 STAFF，不能将干事提升为负责人（20004）；"
                    + "转为 STAFF 时其未归档培训采集表自动移交同单元的操作负责人，操作人不在该单元时仍阻断；"
                    + "必须带 version 和 reason；存在有效负责人引用、任务或培训分配、下属干事、草稿/待审填报或在途调整时返回 40008；"
                    + "转换后更新 owner_user_id、吊销 refreshToken，历史业务记录不改写")
    @PutMapping("/staff/{userId}/roles")
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "PERMISSION_CHANGE", resourceType = "user", resourceId = "#userId",
            reason = "#request.reason", before = "#result.auditBefore", after = "#result.auditAfter")
    public SystemDtos.RoleChangeView updateManagedRoles(@PathVariable Long userId,
                                                        @Valid @RequestBody SystemDtos.RolesRequest request) {
        return userDeletionService.updateManagedRoles(userId, request);
    }

    @Operation(summary = "删除学院自管账号（逻辑删除）",
            description = "权限：user:create，且当前用户必须为 UNIT_OWNER；仅限同学院纯 STAFF（归属本学院任意负责人即可）或本人创建且同学院的 UNIT_OWNER；"
                    + "必须带 version 和 reason；有效业务引用阻断规则与 ADMIN 删除一致，清理当前关系并吊销 refreshToken")
    @DeleteMapping("/staff/{userId}")
    @PreAuthorize("hasAuthority('user:create')")
    @AuditLog(action = "DELETE", resourceType = "user", resourceId = "#userId", reason = "#request.reason",
            before = "deletionSnapshot(#userId)")
    public void deleteManaged(@PathVariable Long userId,
                              @Valid @RequestBody SystemDtos.UserDeleteRequest request) {
        userDeletionService.deleteManaged(userId, request);
    }

    @Operation(summary = "修改或停用用户",
            description = "权限：system:manage（仅 ADMIN）；可改 name / phone / email / unitId / isEnabled；登录名不可改；"
                    + "不能停用当前登录的管理员账号；停用时吊销全部 refreshToken；必须带 version")
    @PatchMapping("/{userId}")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "UPDATE", resourceType = "user", resourceId = "#userId")
    public SystemDtos.UserItem patch(@PathVariable Long userId, @RequestBody JsonNode body) {
        return userAdminService.patch(userId, body);
    }

    @Operation(summary = "删除用户（逻辑删除）",
            description = "权限：system:manage（仅 ADMIN）；必须带 version 和 1–500 字 reason；禁止删除本人、最后一名启用管理员及仍存在有效业务引用的用户；"
                    + "清理角色、学院关系、干事分配并吊销全部 refreshToken，保留业务历史字段")
    @DeleteMapping("/{userId}")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "DELETE", resourceType = "user", resourceId = "#userId", reason = "#request.reason",
            before = "deletionSnapshot(#userId)")
    public void delete(@PathVariable Long userId,
                       @Valid @RequestBody SystemDtos.UserDeleteRequest request) {
        userDeletionService.delete(userId, request);
    }

    @Operation(summary = "设置用户角色（敏感操作）",
            description = "权限：system:manage（仅 ADMIN）；必须带 reason（≤500 字，落审计）与 version；整体替换用户角色集；"
                    + "响应为 { user }；审计记录变更前后角色（PERMISSION_CHANGE）")
    @PutMapping("/{userId}/roles")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "PERMISSION_CHANGE", resourceType = "user", resourceId = "#userId",
            reason = "#request.reason", before = "#result.auditBefore", after = "#result.auditAfter")
    public SystemDtos.RoleChangeView updateRoles(@PathVariable Long userId,
                                                 @Valid @RequestBody SystemDtos.RolesRequest request) {
        return userAdminService.updateRoles(userId, request);
    }

    @Operation(summary = "查询登录失败锁定账号",
            description = "权限：system:manage（仅 ADMIN）；返回当前登录失败次数大于 0 或锁定截止时间晚于当前时间的未删除用户，"
                    + "含 userId / username / name / loginFailCount / lockedUntil / isEnabled / locked")
    @GetMapping("/login-locks")
    @PreAuthorize("hasAuthority('system:manage')")
    public List<SystemDtos.LoginLockItem> loginLocks() {
        return userAdminService.loginLocks();
    }

    @Operation(summary = "清除全部登录失败锁定",
            description = "权限：system:manage（仅 ADMIN）；清零所有未删除用户的登录失败次数并清除锁定截止时间，返回 clearedCount")
    @PostMapping("/login-locks/clear")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "UNLOCK", resourceType = "user", resourceId = "'login-locks'", after = "#result")
    public SystemDtos.LoginLockClearResult clearLoginLocks() {
        return userAdminService.clearLoginLocks();
    }

    @Operation(summary = "重置用户密码",
            description = "权限：system:manage（仅 ADMIN）；新密码 8–64 位；重置后清除登录锁定并吊销全部 refreshToken（强制重新登录）")
    @PostMapping("/{userId}/password-reset")
    @PreAuthorize("hasAuthority('system:manage')")
    @AuditLog(action = "UPDATE", resourceType = "user", resourceId = "#userId")
    public void resetPassword(@PathVariable Long userId,
                              @Valid @RequestBody SystemDtos.PasswordResetRequest request) {
        userAdminService.resetPassword(userId, request.getPassword());
    }

    public SystemDtos.UserItem deletionSnapshot(Long userId) {
        return userDeletionService.snapshot(userId);
    }

    public record OptionItem(
            @JsonSerialize(using = ToStringSerializer.class) Long id,
            String name,
            String username) {
    }
}
