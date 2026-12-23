<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clearLoginLocks, listLoginLocks } from '@/api/system'
import { formatDateTime } from '@/utils/format'
import { useAutoRefresh } from '@/utils/autoRefresh'
import type { LoginLockItem } from '@/types/system'

const loading = ref(false)
const clearing = ref(false)
const rows = ref<LoginLockItem[]>([])

let loadGeneration = 0

async function load(silent = false): Promise<void> {
  const generation = ++loadGeneration
  if (!silent) loading.value = true
  try {
    const result = await listLoginLocks()
    if (generation === loadGeneration) rows.value = result
  } finally {
    if (!silent && generation === loadGeneration) loading.value = false
  }
}

async function clearAll(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '将清零全部账号的连续登录失败次数并解除锁定，用户可立即重新登录。确认继续？',
      '清除全部登录锁定',
      { type: 'warning', confirmButtonText: '确认清除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  clearing.value = true
  try {
    const result = await clearLoginLocks()
    ElMessage.success(`已清除 ${result.clearedCount} 个账号的登录锁定`)
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    clearing.value = false
  }
}

onMounted(load)

useAutoRefresh(() => load(true))
</script>

<template>
  <div v-loading="loading" class="login-lock-panel">
    <div class="panel-toolbar">
      <div class="panel-hint">
        账号连续登录失败 5 次会被锁定 15 分钟；此处可查看并清除登录失败次数与锁定状态。
      </div>
      <el-button :disabled="loading" @click="load()">刷新</el-button>
      <el-button
        type="primary"
        :loading="clearing"
        :disabled="rows.length === 0"
        @click="clearAll"
      >
        清除全部登录锁定
      </el-button>
    </div>

    <el-table :data="rows" border stripe>
      <el-table-column prop="username" label="登录名" min-width="140" />
      <el-table-column prop="name" label="姓名" min-width="120" />
      <el-table-column prop="loginFailCount" label="连续失败次数" width="120" align="center" />
      <el-table-column label="锁定状态" width="110" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.locked" type="danger" size="small">已锁定</el-tag>
          <el-tag v-else type="warning" size="small">失败计数</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="锁定截止时间" min-width="170">
        <template #default="{ row }">
          {{ row.lockedUntil ? formatDateTime(row.lockedUntil) : '—' }}
        </template>
      </el-table-column>
      <el-table-column label="账号状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="row.isEnabled ? 'success' : 'info'" size="small">
            {{ row.isEnabled ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="当前没有登录失败或锁定的账号" :image-size="60" />
      </template>
    </el-table>
  </div>
</template>

<style scoped>
.panel-toolbar {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
  flex-wrap: wrap;
}

.panel-hint {
  flex: 1;
  min-width: 240px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

@media (max-width: 768px) {
  .panel-toolbar :deep(.el-button) {
    min-width: 44px;
    min-height: 44px;
  }
}
</style>
