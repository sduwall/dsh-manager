<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listRateLimitRules,
  createRateLimitRule,
  updateRateLimitRule,
  deleteRateLimitRule,
  refreshRateLimitCache,
  getRateLimitSetting,
  saveRateLimitSetting,
} from '@/api/rateLimit'
import type {
  ApiRateLimitRule,
  ApiRateLimitRuleSavePayload,
  RateLimitScope,
  RateLimitFallback,
  ApiRateLimitSetting,
} from '@/types/api'

const rules = ref<ApiRateLimitRule[]>([])
const loading = ref(false)

// ---- 全局兜底设置（fallback / node-count）----
const setting = ref<ApiRateLimitSetting | null>(null)
const settingSaving = ref(false)
const settingForm = reactive<{ fallback: RateLimitFallback; nodeCount: number }>({
  fallback: 'DB',
  nodeCount: 1,
})

async function loadSetting() {
  try {
    const s = await getRateLimitSetting()
    setting.value = s
    settingForm.fallback = s.fallback
    settingForm.nodeCount = s.nodeCount
  } catch {
    // 读取失败不阻塞规则页
  }
}

async function onSaveSetting() {
  if (settingForm.nodeCount < 1) return ElMessage.warning('集群机器数至少 1')
  settingSaving.value = true
  try {
    const s = await saveRateLimitSetting({
      fallback: settingForm.fallback,
      nodeCount: settingForm.nodeCount,
    })
    setting.value = s
    ElMessage.success('兜底设置已保存，集群即时生效')
  } finally {
    settingSaving.value = false
  }
}

const scopeOptions: { value: RateLimitScope; label: string }[] = [
  { value: 'IP', label: '按客户端 IP' },
  { value: 'TOKEN', label: '按共享 Token' },
  { value: 'CLIENT', label: '按客户端标识(X-Client-Id)' },
  { value: 'GLOBAL', label: '全局单一计数' },
  { value: 'API', label: '按 API 路径(每个接口独立限额)' },
]

function scopeLabel(scope: string): string {
  return scopeOptions.find((o) => o.value === scope)?.label ?? scope
}

async function loadRules() {
  loading.value = true
  try {
    rules.value = await listRateLimitRules()
  } finally {
    loading.value = false
  }
}

async function onRefreshCache() {
  await refreshRateLimitCache()
  ElMessage.success('已通知各实例刷新限流缓存')
  await loadRules()
}

// ---- 新增 / 编辑弹窗 ----
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const form = reactive<ApiRateLimitRuleSavePayload & { name: string }>({
  name: '',
  pathPattern: '',
  scope: 'IP',
  limitCount: 10,
  windowSeconds: 60,
  enabled: true,
})

function openCreate() {
  editingId.value = null
  form.name = ''
  form.pathPattern = ''
  form.scope = 'IP'
  form.limitCount = 10
  form.windowSeconds = 60
  form.enabled = true
  dialogVisible.value = true
}

function openEdit(row: ApiRateLimitRule) {
  editingId.value = row.id
  form.name = row.name
  form.pathPattern = row.pathPattern
  form.scope = row.scope
  form.limitCount = row.limitCount
  form.windowSeconds = row.windowSeconds
  form.enabled = row.enabled === 1
  dialogVisible.value = true
}

async function onSave() {
  if (!form.name.trim()) return ElMessage.warning('请填写规则名称')
  if (!form.pathPattern.trim().startsWith('/')) return ElMessage.warning('路径匹配必须以 / 开头')
  saving.value = true
  try {
    const payload: ApiRateLimitRuleSavePayload = {
      name: form.name.trim(),
      pathPattern: form.pathPattern.trim(),
      scope: form.scope,
      limitCount: form.limitCount,
      windowSeconds: form.windowSeconds,
      enabled: form.enabled,
    }
    if (editingId.value == null) {
      await createRateLimitRule(payload)
      ElMessage.success('规则已新增，集群即时生效')
    } else {
      await updateRateLimitRule(editingId.value, payload)
      ElMessage.success('规则已更新，集群即时生效')
    }
    dialogVisible.value = false
    await loadRules()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: ApiRateLimitRule) {
  await ElMessageBox.confirm(`确认删除限流规则「${row.name}」？`, '删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  })
  await deleteRateLimitRule(row.id)
  ElMessage.success('规则已删除')
  await loadRules()
}

onMounted(() => {
  loadRules()
  loadSetting()
})
</script>

<template>
  <div class="rl-page">
    <div class="rl-header">
      <div>
        <h2 class="rl-title">API 限流配置</h2>
        <p class="rl-sub">默认无任何规则即不限流；规则按路径匹配生效，支持按 IP / Token / 客户端 / 全局维度计数。</p>
      </div>
      <div class="rl-actions">
        <el-button :icon="'Refresh'" :loading="loading" @click="onRefreshCache">刷新缓存</el-button>
        <el-button type="primary" :icon="'Plus'" @click="openCreate">新增规则</el-button>
      </div>
    </div>

    <el-card class="rl-setting-card" shadow="never">
      <template #header>
        <span class="rl-setting-title">全局兜底设置（Redis 不可用时的限流计数器）</span>
      </template>
      <el-form label-width="110px" inline class="rl-setting-form">
        <el-form-item label="兜底类型" required>
          <el-select v-model="settingForm.fallback" style="width: 220px">
            <el-option label="数据库计数 (DB)" value="DB" />
            <el-option label="本地内存 (LOCAL)" value="LOCAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="集群机器数" required>
          <el-input-number
            v-model="settingForm.nodeCount"
            :min="1"
            :max="1000"
            :disabled="settingForm.fallback !== 'LOCAL'"
          />
          <span class="rl-unit">台</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="settingSaving" @click="onSaveSetting">保存设置</el-button>
        </el-form-item>
      </el-form>
      <div class="rl-tip">
        当 Redis 关闭时，限流计数器按此处选择：<b>DB</b> = 数据库集中计数（集群一致）；
        <b>LOCAL</b> = 进程内内存（零延迟，单机限额 = 总量 ÷ 机器数）。修改后集群各实例即时生效，无需重启。
        选 LOCAL 时请填写真实后端节点数，否则单机限额偏高。
      </div>
    </el-card>

    <el-table :data="rules" v-loading="loading" border stripe class="rl-table">
      <el-table-column prop="name" label="规则名称" min-width="140" />
      <el-table-column prop="pathPattern" label="路径匹配" min-width="240">
        <template #default="{ row }">
          <code class="rl-path">{{ row.pathPattern }}</code>
        </template>
      </el-table-column>
      <el-table-column label="维度" width="160">
        <template #default="{ row }">{{ scopeLabel(row.scope) }}</template>
      </el-table-column>
      <el-table-column label="次数 / 窗口" width="160" align="center">
        <template #default="{ row }">
          <span class="rl-limit">{{ row.limitCount }}</span>
          <span class="rl-sep">/</span>
          <span>{{ row.windowSeconds }}s</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.enabled === 1 ? 'success' : 'info'" effect="light">
            {{ row.enabled === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <span>暂无限流规则（默认全局不限流）</span>
      </template>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId == null ? '新增限流规则' : '编辑限流规则'"
      width="520px"
      append-to-body
    >
      <el-form label-width="96px" class="rl-form">
        <el-form-item label="规则名称" required>
          <el-input v-model="form.name" placeholder="如 反馈提交限流" maxlength="64" />
        </el-form-item>
        <el-form-item label="路径匹配" required>
          <el-input v-model="form.pathPattern" placeholder="/api/v1/client/feedback/submit 或 /api/v1/client/**" />
          <div class="rl-tip">Ant 风格；具体路径优先于 ** 通配</div>
        </el-form-item>
        <el-form-item label="限流维度" required>
          <el-select v-model="form.scope" style="width: 100%">
            <el-option v-for="o in scopeOptions" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="窗口内次数" required>
          <el-input-number v-model="form.limitCount" :min="1" :max="100000" />
        </el-form-item>
        <el-form-item label="限流窗口" required>
          <el-input-number v-model="form.windowSeconds" :min="1" :max="86400" />
          <span class="rl-unit">秒</span>
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.rl-page { padding: 16px; }
.rl-header { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 16px; }
.rl-title { margin: 0 0 4px; font-size: 18px; font-weight: 600; color: #303133; }
.rl-sub { margin: 0; font-size: 12px; color: #909399; }
.rl-actions { display: flex; gap: 8px; }
.rl-table { background: #fff; border-radius: 8px; }
.rl-path { background: #f5f7fa; padding: 2px 6px; border-radius: 4px; font-size: 12px; color: #1f2a44; }
.rl-limit { color: #f56c6c; font-weight: 600; }
.rl-sep { margin: 0 4px; color: #c0c4cc; }
.rl-tip { font-size: 12px; color: #909399; margin-top: 4px; }
.rl-unit { margin-left: 8px; color: #909399; font-size: 13px; }
.rl-setting-card { margin-bottom: 16px; background: #fff; border-radius: 8px; }
.rl-setting-title { font-size: 14px; font-weight: 600; color: #303133; }
.rl-setting-form { margin-bottom: 4px; }
</style>
