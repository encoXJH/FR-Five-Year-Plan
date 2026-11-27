<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deleteManagedUser,
  deleteUser,
  listUsers,
  resetStaffUserPassword,
  resetUserPassword,
  setUserRoles,
  updateStaffUser,
  updateUser,
} from '@/api/system'
import { listOrgUnits } from '@/api/orgUnit'
import type { OrgUnit } from '@/api/orgUnit'
import { useUserStore } from '@/stores/user'
import { enumLabel, enumOptions } from '@/utils/enumLabels'
import { EMPTY_DISPLAY } from '@/utils/format'
import { useAutoRefresh } from '@/utils/autoRefresh'
import ReasonDialog from '@/components/ReasonDialog.vue'
import type { Role } from '@/types/enums'
import type { SystemUser } from '@/types/system'

const props = withDefaults(
  defineProps<{ readonly?: boolean; unitOwnerDirectory?: boolean }>(),
  { readonly: false, unitOwnerDirectory: false },
)
const userStore = useUserStore()
const router = useRouter()

const loading = ref(false)
const rows = ref<SystemUser[]>([])
const total = ref(0)
const units = ref<OrgUnit[]>([])

const filters = reactive({
  keyword: '',
  unitId: '' as string,
  role: '' as string,
  isEnabled: '' as '' | boolean,
  page: 1,
  pageSize: 20,
})

const roleOptions = computed(() => {
  const options = enumOptions('Role', userStore.enums)
  return props.unitOwnerDirectory
    ? options.filter((option) => ['UNIT_OWNER', 'STAFF'].includes(option.value))
    : options
})
const isAdmin = computed(() =>
  !props.readonly && !props.unitOwnerDirectory && userStore.roles.includes('ADMIN'),
)
const isManagedDirectory = computed(() =>
  !props.readonly && props.unitOwnerDirectory && userStore.roles.includes('UNIT_OWNER'),
)
const showManagement = computed(() => isAdmin.value || isManagedDirectory.value)
const alertTitle = computed(() => isManagedDirectory.value ? '学院账号管理' : '全校人员查询')
const alertDescription = computed(() => isManagedDirectory.value
  ? '本学院任意负责人归属的干事及本人创建的学院项目负责人可编辑、删除及转换角色，其他账号仅支持查看。'
  : '可按姓名、工号、所属单元、角色和状态查找全校人员，人员信息仅支持查看。')

function canManage(row: SystemUser): boolean {
  return isManagedDirectory.value && row.manageable === true
}

let loadSequence = 0

async function load(silent = false): Promise<void> {
  const sequence = ++loadSequence
  if (!silent) loading.value = true
  try {
    const result = await listUsers({
      keyword: filters.keyword.trim() || undefined,
      unitId: filters.unitId || undefined,
      role: filters.role || undefined,
      isEnabled: filters.isEnabled === '' ? undefined : filters.isEnabled,
      page: filters.page,
      pageSize: filters.pageSize,
    })
    if (sequence === loadSequence) {
      rows.value = result.items
      total.value = result.total
    }
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

function search(): void {
  filters.page = 1
  load()
}

// ---------- 新增 / 编辑 ----------
const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<SystemUser | null>(null)
const form = reactive({
  name: '',
  username: '',
  phone: '',
  unitId: '' as string,
  isEnabled: true,
  role: '' as Role | '',
  roleReason: '',
})
const editingManaged = computed(() => editing.value ? canManage(editing.value) : false)
const editingRoleChanged = computed(() =>
  editingManaged.value && editing.value?.roles[0] !== form.role,
)
const editRoleOptions = computed(() => {
  if (editingManaged.value && editing.value?.roles[0] === 'STAFF') {
    return roleOptions.value.filter((option) => option.value === 'STAFF')
  }
  return roleOptions.value
})
const editingUnitOptions = computed(() => {
  if (!editingManaged.value) return units.value
  const ownUnitIds = [...(userStore.userInfo?.unitIds ?? userStore.dataScope?.unitIds ?? [])]
  const primaryUnitId = userStore.userInfo?.unitId ?? userStore.dataScope?.unitId
  if (primaryUnitId && !ownUnitIds.includes(primaryUnitId)) ownUnitIds.push(primaryUnitId)
  const own = new Set(ownUnitIds)
  return units.value.filter((unit) => own.has(unit.id))
})

function openCreate(): void {
  void router.push('/users/create')
}

function openEdit(row: SystemUser): void {
  editing.value = row
  form.name = row.name
  form.username = row.username
  form.phone = ''
  form.unitId = row.unitId ?? ''
  form.isEnabled = row.isEnabled
  form.role = row.roles[0] ?? ''
  form.roleReason = ''
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!editing.value) return
  if (!form.name.trim()) {
    ElMessage.warning('请填写姓名')
    return
  }
  if (editingManaged.value && !form.unitId) {
    ElMessage.warning('请选择所属单元')
    return
  }
  if (editingManaged.value && !form.role) {
    ElMessage.warning('请选择角色')
    return
  }
  if (editingRoleChanged.value && !form.roleReason.trim()) {
    ElMessage.warning('转换角色请填写原因')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      unitId: form.unitId || null,
      isEnabled: form.isEnabled,
      version: editing.value.version,
    }
    if (editingManaged.value) {
      await updateStaffUser(editing.value.id, {
        ...payload,
        unitId: form.unitId,
        phone: form.phone.trim() || undefined,
        role: form.role as Role,
        reason: editingRoleChanged.value ? form.roleReason.trim() : undefined,
      })
    } else {
      await updateUser(editing.value.id, payload)
    }
    ElMessage.success('用户已更新')
    dialogVisible.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

// ---------- 停用 / 启用 ----------
async function toggleEnabled(row: SystemUser): Promise<void> {
  if (row.isEnabled) {
    try {
      await ElMessageBox.confirm(`确认停用用户「${row.name}」？停用后无法登录。`, '停用用户', {
        confirmButtonText: '确认停用',
        cancelButtonText: '取消',
        type: 'warning',
      })
    } catch {
      return
    }
  }
  try {
    if (canManage(row)) {
      await updateStaffUser(row.id, { isEnabled: !row.isEnabled, version: row.version })
    } else {
      await updateUser(row.id, { isEnabled: !row.isEnabled, version: row.version })
    }
    ElMessage.success(row.isEnabled ? '已停用' : '已启用')
    await load()
  } catch {
    // 拦截器已提示
  }
}

// ---------- 重置密码（管理员直接设置新密码；重置后该用户全部 refreshToken 被吊销） ----------
async function handleResetPassword(row: SystemUser): Promise<void> {
  let password: string
  try {
    const result = await ElMessageBox.prompt(
      `为「${row.name}」设置新密码（8–64 位），重置后该用户需重新登录。`,
      '重置密码',
      {
        confirmButtonText: '确认重置',
        cancelButtonText: '取消',
        inputType: 'password',
        inputPlaceholder: '请输入新密码',
        inputValidator: (v: string) =>
          (v && v.length >= 8 && v.length <= 64) || '密码长度须为 8–64 位',
      },
    )
    password = result.value
  } catch {
    return
  }
  try {
    if (canManage(row)) {
      await resetStaffUserPassword(row.id, { password, version: row.version })
    } else {
      await resetUserPassword(row.id, password)
    }
    ElMessage.success('密码已重置，该用户需重新登录')
  } catch {
    // 拦截器已提示
  }
}

// ---------- 逻辑删除（保留历史业务记录；当前负责人引用和在途业务由服务端阻断） ----------
const deleteVisible = ref(false)
const deleteSaving = ref(false)
const deleteTarget = ref<SystemUser | null>(null)

function openDelete(row: SystemUser): void {
  deleteTarget.value = row
  deleteVisible.value = true
}

async function submitDelete(reason: string): Promise<void> {
  if (!deleteTarget.value) return
  deleteSaving.value = true
  try {
    if (canManage(deleteTarget.value)) {
      await deleteManagedUser(deleteTarget.value.id, { version: deleteTarget.value.version, reason })
    } else {
      await deleteUser(deleteTarget.value.id, { version: deleteTarget.value.version, reason })
    }
    ElMessage.success('用户已删除，历史业务记录保留')
    deleteVisible.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    deleteSaving.value = false
  }
}

// ---------- 设置角色（敏感操作：先选角色，再用 ReasonDialog 填原因，UI 规范 7.5） ----------
const rolesVisible = ref(false)
const rolesSaving = ref(false)
const rolesTarget = ref<SystemUser | null>(null)
const rolesForm = reactive({ roles: [] as Role[] })
const reasonVisible = ref(false)
const roleAssignmentOptions = computed(() =>
  roleOptions.value.filter((option) =>
    option.value !== 'STAFF' || rolesTarget.value?.roles.includes('STAFF')),
)

function openSetRoles(row: SystemUser): void {
  rolesTarget.value = row
  rolesForm.roles = [...row.roles]
  rolesVisible.value = true
}

function proceedSetRoles(): void {
  if (rolesForm.roles.length === 0) {
    ElMessage.warning('请至少选择一个角色')
    return
  }
  rolesVisible.value = false
  reasonVisible.value = true
}

async function submitRoles(reason: string): Promise<void> {
  if (!rolesTarget.value) return
  rolesSaving.value = true
  try {
    await setUserRoles(rolesTarget.value.id, {
      roles: rolesForm.roles,
      reason,
      version: rolesTarget.value.version,
    })
    ElMessage.success('角色已更新')
    reasonVisible.value = false
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    rolesSaving.value = false
  }
}

onMounted(() => {
  load()
  listOrgUnits()
    .then((list) => {
      units.value = list
    })
    .catch(() => undefined)
})

useAutoRefresh(() => load(true))
</script>

<template>
  <div>
    <el-alert
      v-if="!isAdmin"
      class="directory-alert"
      type="info"
      :closable="false"
      :title="alertTitle"
      :description="alertDescription"
    />
    <div class="panel-toolbar">
      <el-input
        v-model="filters.keyword"
        placeholder="姓名 / 工号"
        clearable
        style="width: 200px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-select
        v-model="filters.unitId"
        clearable
        placeholder="所属单元"
        style="width: 180px"
        @change="search"
      >
        <el-option v-for="u in units" :key="u.id" :label="`${u.code} ${u.name}`" :value="u.id" />
      </el-select>
      <el-select
        v-model="filters.role"
        clearable
        placeholder="全部角色"
        aria-label="按角色筛选"
        style="width: 190px"
        @change="search"
      >
        <el-option v-for="o in roleOptions" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-select
        v-model="filters.isEnabled"
        clearable
        placeholder="全部状态"
        aria-label="按状态筛选"
        style="width: 140px"
        @change="search"
      >
        <el-option label="启用" :value="true" />
        <el-option label="停用" :value="false" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <div v-if="showManagement" class="app-action-row panel-actions">
      <el-button type="primary" @click="openCreate">新增用户</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="name" label="姓名" width="110" />
      <el-table-column prop="username" label="工号" width="120" />
      <el-table-column label="手机号" width="130">
        <template #default="{ row }">{{ row.phone ?? EMPTY_DISPLAY }}</template>
      </el-table-column>
      <el-table-column label="所属单元" min-width="140">
        <template #default="{ row }">{{ row.unitName ?? EMPTY_DISPLAY }}</template>
      </el-table-column>
      <el-table-column label="角色" min-width="200">
        <template #default="{ row }">
          <el-tag
            v-for="r in row.roles"
            :key="r"
            size="small"
            effect="plain"
            class="role-tag"
          >
            {{ enumLabel('Role', r, userStore.enums) }}
          </el-tag>
          <span v-if="row.roles.length === 0">{{ EMPTY_DISPLAY }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.isEnabled ? 'success' : 'info'">
            {{ row.isEnabled ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="showManagement" label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <template v-if="isAdmin || canManage(row)">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="isAdmin" link type="primary" size="small" @click="openSetRoles(row)">设置角色</el-button>
            <el-dropdown trigger="click" class="more-dropdown">
              <el-button link type="primary" size="small">更多</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item @click="handleResetPassword(row)">重置密码</el-dropdown-item>
                  <el-dropdown-item @click="toggleEnabled(row)">
                    {{ row.isEnabled ? '停用' : '启用' }}
                  </el-dropdown-item>
                  <el-dropdown-item divided class="delete-menu-item" @click="openDelete(row)">删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
          <span v-else class="readonly-text">只读</span>
        </template>
      </el-table-column>
    </el-table>
    <div class="pagination-bar">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :current-page="filters.page"
        :page-size="filters.pageSize"
        :page-sizes="[20, 50, 100]"
        @size-change="
          (s: number) => {
            filters.pageSize = s
            filters.page = 1
            load()
          }
        "
        @current-change="
          (p: number) => {
            filters.page = p
            load()
          }
        "
      />
    </div>

    <template v-if="showManagement">
      <el-dialog v-model="dialogVisible" :title="editingManaged ? '编辑学院账号' : '编辑用户'" width="480px">
      <el-form label-width="90px">
        <el-form-item label="姓名" required>
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="工号" required>
          <el-input v-model="form.username" disabled />
        </el-form-item>
        <el-form-item v-if="editingManaged" label="手机号">
          <el-input v-model="form.phone" maxlength="32" placeholder="留空则不修改手机号" />
        </el-form-item>
        <el-form-item label="所属单元" :required="editingManaged">
          <el-select v-model="form.unitId" :clearable="!editingManaged" style="width: 100%">
            <el-option
              v-for="u in editingUnitOptions"
              :key="u.id"
              :label="`${u.code} ${u.name}`"
              :value="u.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="editingManaged" label="角色" required>
          <el-select v-model="form.role" style="width: 100%">
            <el-option v-for="o in editRoleOptions" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <div class="field-tip">学院负责人仅可将负责人转为干事（其未归档培训采集表自动移交给您）；新增或提升学院负责人须由平台管理员操作。</div>
        </el-form-item>
        <el-form-item v-if="editingRoleChanged" label="调整原因" required>
          <el-input
            v-model="form.roleReason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="转换角色必须填写原因"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.isEnabled" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-if="isAdmin" v-model="rolesVisible" title="设置角色" width="480px">
      <el-form label-width="90px">
        <el-form-item label="用户">
          <span>{{ rolesTarget?.name }}（{{ rolesTarget?.username }}）</span>
        </el-form-item>
        <el-form-item label="角色" required>
          <el-select v-model="rolesForm.roles" multiple style="width: 100%">
            <el-option v-for="o in roleAssignmentOptions" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rolesVisible = false">取消</el-button>
        <el-button type="primary" @click="proceedSetRoles">确定</el-button>
      </template>
    </el-dialog>

    <ReasonDialog
      v-if="isAdmin"
      v-model="reasonVisible"
      title="修改用户角色"
      :target="rolesTarget ? `${rolesTarget.name}（${rolesTarget.username}）` : ''"
      confirm-text="确认修改"
      :loading="rolesSaving"
      @confirm="submitRoles"
    />
    <ReasonDialog
      v-model="deleteVisible"
      title="删除用户"
      :target="deleteTarget ? `${deleteTarget.name}（${deleteTarget.username}）` : ''"
      confirm-text="确认删除"
      :loading="deleteSaving"
      @confirm="submitDelete"
    />
    </template>
  </div>
</template>

<style scoped>
.directory-alert {
  margin-bottom: var(--space-4);
}

.panel-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.panel-actions {
  margin-bottom: var(--space-4);
}

.more-dropdown {
  margin-left: 12px;
}

:deep(.delete-menu-item) {
  color: var(--el-color-danger);
}

@media (max-width: 768px) {
  .panel-toolbar :deep(.el-button),
  .panel-actions :deep(.el-button),
  :deep(.el-table .el-button) {
    min-width: 44px;
    min-height: 44px;
  }
}

@media (max-width: 600px) {
  .panel-toolbar {
    align-items: stretch;
    flex-direction: column;
  }

  .panel-toolbar :deep(.el-input),
  .panel-toolbar :deep(.el-select),
  .panel-toolbar :deep(.el-button) {
    width: 100% !important;
    margin-left: 0;
  }
}

.role-tag {
  margin-right: 4px;
}

.readonly-text {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.field-tip {
  width: 100%;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 20px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--space-4);
}
</style>
