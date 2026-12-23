import type { OrgUnitType, Role } from './enums'

/** 执行单元（GET /org-units；API 15.10，编码与类型创建后不可改） */
export interface OrgUnitAdmin {
  id: string
  code: string
  name: string
  type: OrgUnitType | string | null
  sort: number | null
  isEnabled: boolean
  isBAssignable: boolean
  version: number
}

export interface OrgUnitSaveRequest {
  name?: string
  type?: string | null
  sort?: number | null
  isEnabled?: boolean
  isBAssignable?: boolean
  version?: number
}

/** 组织架构节点（GET /org-departments/tree；只读） */
export interface OrgDepartmentNode {
  id: string
  parentId: string
  name: string
  category: string
  sort: number
  isEnabled: boolean
  children: OrgDepartmentNode[]
}

/** 专业群（GET /major-groups） */
export interface MajorGroup {
  id: string
  name: string
  unitId: string | null
  unitName: string | null
  ownerId: string | null
  ownerName: string | null
  isEnabled: boolean
  version: number
}

export interface MajorGroupSaveRequest {
  name?: string
  unitId?: string | null
  ownerId?: string | null
  isEnabled?: boolean
  version?: number
}

/** 用户（GET /users，系统管理；手机号已脱敏） */
export interface SystemUser {
  id: string
  username: string
  name: string
  phone?: string | null
  email?: string | null
  unitId: string | null
  unitName: string | null
  roles: Role[]
  isEnabled: boolean
  lastLoginAt?: string | null
  version: number
  unitIds?: string[]
  createdBy?: string | null
  manageable?: boolean
}

export interface SystemUserSaveRequest {
  name?: string
  username?: string
  password?: string
  phone?: string | null
  email?: string | null
  unitId?: string | null
  unitIds?: string[]
  ownerUserId?: string | null
  roles?: Role[]
  isEnabled?: boolean
  version?: number
}

export interface UserImportPreviewRow {
  rowNum: number
  name: string | null
  username: string | null
  phone: string | null
  roles: string[]
  primaryUnitCode: string | null
  otherUnitCodes: string[]
  valid: boolean
  errors: string[]
}

/** POST /users/import-preview 响应 */
export interface UserImportPreviewResult {
  importId: string
  totalRows: number
  validRows: number
  invalidRows: number
  rows: UserImportPreviewRow[]
}

export interface UserImportConfirmRequest {
  importId: string
  initialPassword: string
}

/** POST /users/import-confirm 响应 */
export interface UserImportConfirmResult {
  createdCount: number
  userIds: string[]
}

/** 学院用户管理中的纯干事（GET /users/staff；手机号已脱敏） */
export interface StaffUser extends SystemUser {
  ownerUserId?: string | null
  ownerName?: string | null
}

export type StaffUserQuery = {
  keyword?: string
  unitId?: string
  isEnabled?: boolean
  page?: number
  pageSize?: number
}

/** PATCH /users/staff/{userId}；phone 缺省表示不修改 */
export interface StaffUserUpdateRequest {
  name?: string
  phone?: string
  unitId?: string
  isEnabled?: boolean
  role?: Role
  reason?: string
  version: number
}

export interface StaffPasswordResetRequest {
  password: string
  version: number
}

export interface SystemUserDeleteRequest {
  version: number
  reason: string
}

/** PUT /users/{userId}/roles 请求体（敏感操作必须带 reason，API 第 10 章） */
export interface SetUserRolesRequest {
  roles: Role[]
  reason: string
  version?: number
}

/** 登录失败锁定账号（GET /users/login-locks） */
export interface LoginLockItem {
  userId: string
  username: string
  name: string
  loginFailCount: number
  lockedUntil: string | null
  isEnabled: boolean
  locked: boolean
}

/** 清除登录锁定结果 */
export interface LoginLockClearResult {
  clearedCount: number
}

/** 自定义字典项（GET /dicts/{dictType}；PUT 整体替换，按 code 匹配） */
export interface DictItem {
  /** 已存在项的 id（新增不传） */
  id?: string
  code: string
  label: string
  sort?: number | null
  isEnabled?: boolean
}

/** 系统参数项（GET /settings；逐项乐观锁） */
export interface SettingItem {
  id: string
  key: string
  value: string
  valueType: 'NUMBER' | 'BOOLEAN' | 'JSON' | 'STRING' | string
  description: string | null
  version: number
}

/** GET /settings 响应 */
export interface SystemSettings {
  items: SettingItem[]
}

/** PATCH /settings 请求项（key + value + version） */
export interface SettingPatchItem {
  key: string
  value: string
  version: number
}

/** GET /role-permissions 中的单个角色权限配置 */
export interface RoleItem {
  role: Role
  roleName: string
  permissions: string[]
  version: number
}

/** 可配置权限定义；lockedRoles 优先于 configurableRoles */
export interface PermissionDefinition {
  code: string
  name: string
  group: string
  description: string
  configurableRoles: Role[]
  lockedRoles: Role[]
}

export interface RolePermissionResponse {
  roles: RoleItem[]
  permissions: PermissionDefinition[]
}

export interface RolePermissionSaveRequest {
  permissions: string[]
  reason: string
  version: number
}
