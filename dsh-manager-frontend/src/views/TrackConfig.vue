<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listTrackConfigs,
  createTrackConfig,
  updateTrackConfig,
  deleteTrackConfig,
  refreshTrackConfigCache,
} from '@/api/track'
import type { TrackConfigItem, TrackConfigSavePayload } from '@/types/api'

const configs = ref<TrackConfigItem[]>([])
const loading = ref(false)
const appIdFilter = ref('')

async function loadConfigs() {
  loading.value = true
  try {
    configs.value = await listTrackConfigs(appIdFilter.value.trim() || undefined)
  } finally {
    loading.value = false
  }
}

async function onRefreshCache() {
  await refreshTrackConfigCache()
  ElMessage.success('已清空配置缓存，SDK 下次拉取即生效')
  await loadConfigs()
}

/** 维度白名单 JSON 文本 -> 展示文案 */
function dimensionText(raw?: string | null): string {
  if (!raw) return '不限制'
  try {
    const arr = JSON.parse(raw)
    return Array.isArray(arr) && arr.length > 0 ? arr.join(', ') : '不限制'
  } catch {
    return raw
  }
}

// ---- 新增 / 编辑弹窗 ----
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const form = reactive<{
  appId: string
  event: string
  eventDesc: string
  enabled: boolean
  sampleRate: number
  allowDimensions: string
  remark: string
}>({
  appId: '',
  event: '',
  eventDesc: '',
  enabled: true,
  sampleRate: 1,
  allowDimensions: '',
  remark: '',
})

function openCreate() {
  editingId.value = null
  form.appId = appIdFilter.value.trim()
  form.event = ''
  form.eventDesc = ''
  form.enabled = true
  form.sampleRate = 1
  form.allowDimensions = ''
  form.remark = ''
  dialogVisible.value = true
}

function openEdit(row: TrackConfigItem) {
  editingId.value = row.id
  form.appId = row.appId
  form.event = row.event
  form.eventDesc = row.eventDesc ?? ''
  form.enabled = row.enabled === 1
  form.sampleRate = row.sampleRate
  form.allowDimensions = parseDimensions(row.allowDimensions).join(',')
  form.remark = row.remark ?? ''
  dialogVisible.value = true
}

function parseDimensions(raw?: string | null): string[] {
  if (!raw) return []
  try {
    const arr = JSON.parse(raw)
    return Array.isArray(arr) ? arr.map((v) => String(v)) : []
  } catch {
    return []
  }
}

async function onSave() {
  if (!form.appId.trim()) return ElMessage.warning('请填写应用标识 appId')
  if (!form.event.trim()) return ElMessage.warning('请填写事件名 event')
  if (form.sampleRate < 0 || form.sampleRate > 1) return ElMessage.warning('采样率取值范围 0 ~ 1')
  saving.value = true
  try {
    const payload: TrackConfigSavePayload = {
      appId: form.appId.trim(),
      event: form.event.trim(),
      eventDesc: form.eventDesc.trim() || undefined,
      enabled: form.enabled,
      sampleRate: form.sampleRate,
      allowDimensions: form.allowDimensions
        .split(',')
        .map((s) => s.trim())
        .filter((s) => s.length > 0),
      remark: form.remark.trim() || undefined,
    }
    if (editingId.value == null) {
      await createTrackConfig(payload)
      ElMessage.success('埋点配置已新增')
    } else {
      await updateTrackConfig(editingId.value, payload)
      ElMessage.success('埋点配置已更新')
    }
    dialogVisible.value = false
    await loadConfigs()
  } finally {
    saving.value = false
  }
}

async function onDelete(row: TrackConfigItem) {
  await ElMessageBox.confirm(`确认删除埋点配置「${row.appId} / ${row.event}」？`, '删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消',
  })
  await deleteTrackConfig(row.id)
  ElMessage.success('配置已删除')
  await loadConfigs()
}

/** 表格内直接切换开关 */
async function onToggleEnabled(row: TrackConfigItem, val: boolean) {
  try {
    await updateTrackConfig(row.id, {
      appId: row.appId,
      event: row.event,
      eventDesc: row.eventDesc,
      enabled: val,
      sampleRate: row.sampleRate,
      allowDimensions: parseDimensions(row.allowDimensions),
      remark: row.remark,
    })
    ElMessage.success(val ? '已开启采集' : '已关闭采集')
  } finally {
    await loadConfigs()
  }
}

onMounted(() => {
  loadConfigs()
})
</script>

<template>
  <div class="tc-page">
    <div class="tc-header">
      <div>
        <h2 class="tc-title">埋点配置</h2>
        <p class="tc-sub">
          SDK 低频拉取本配置并本地缓存，本地判断事件开关与采样，不满足直接丢弃，满足才上报 /v1/track。
        </p>
      </div>
      <div class="tc-actions">
        <el-input
          v-model="appIdFilter"
          placeholder="按 appId 过滤"
          clearable
          style="width: 200px"
          @keyup.enter="loadConfigs"
          @clear="loadConfigs"
        />
        <el-button :loading="loading" @click="loadConfigs">查询</el-button>
        <el-button :loading="loading" @click="onRefreshCache">刷新缓存</el-button>
        <el-button type="primary" @click="openCreate">新增配置</el-button>
      </div>
    </div>

    <el-table :data="configs" v-loading="loading" border stripe class="tc-table">
      <el-table-column prop="appId" label="应用标识" min-width="120" />
      <el-table-column prop="event" label="事件名" min-width="180">
        <template #default="{ row }">
          <code class="tc-event">{{ row.event }}</code>
        </template>
      </el-table-column>
      <el-table-column prop="eventDesc" label="事件说明" min-width="150" />
      <el-table-column label="采样率" width="100" align="center">
        <template #default="{ row }">{{ row.sampleRate }}</template>
      </el-table-column>
      <el-table-column label="允许维度" min-width="200">
        <template #default="{ row }">
          <span class="tc-dim">{{ dimensionText(row.allowDimensions) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="采集开关" width="110" align="center">
        <template #default="{ row }">
          <el-switch
            :model-value="row.enabled === 1"
            @update:model-value="(v: boolean) => onToggleEnabled(row, v)"
          />
        </template>
      </el-table-column>
      <el-table-column prop="updateTime" label="更新时间" width="170" />
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <span>暂无埋点配置（未配置的事件默认不采集）</span>
      </template>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId == null ? '新增埋点配置' : '编辑埋点配置'"
      width="560px"
      append-to-body
    >
      <el-form label-width="100px" class="tc-form">
        <el-form-item label="应用标识" required>
          <el-input v-model="form.appId" placeholder="如 dsh-web / dsh-ide" maxlength="64" />
        </el-form-item>
        <el-form-item label="事件名" required>
          <el-input v-model="form.event" placeholder="如 capability_install" maxlength="128" />
          <div class="tc-tip">同一 appId 下事件名唯一</div>
        </el-form-item>
        <el-form-item label="事件说明">
          <el-input v-model="form.eventDesc" placeholder="如 能力安装事件" maxlength="128" />
        </el-form-item>
        <el-form-item label="采样率" required>
          <el-input-number v-model="form.sampleRate" :min="0" :max="1" :step="0.1" :precision="2" />
          <span class="tc-unit">1 = 全采，0 = 不采</span>
        </el-form-item>
        <el-form-item label="允许维度">
          <el-input
            v-model="form.allowDimensions"
            placeholder="逗号分隔，如 capCode,capName,tenantId；留空表示不限制"
          />
          <div class="tc-tip">SDK 按此白名单裁剪 entry_detail 字段</div>
        </el-form-item>
        <el-form-item label="是否采集">
          <el-switch v-model="form.enabled" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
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
.tc-page { padding: 16px; }
.tc-header { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 16px; }
.tc-title { margin: 0 0 4px; font-size: 18px; font-weight: 600; color: #303133; }
.tc-sub { margin: 0; font-size: 12px; color: #909399; }
.tc-actions { display: flex; gap: 8px; }
.tc-table { background: #fff; border-radius: 8px; }
.tc-event { background: #f5f7fa; padding: 2px 6px; border-radius: 4px; font-size: 12px; color: #1f2a44; }
.tc-dim { font-size: 12px; color: #606266; }
.tc-tip { font-size: 12px; color: #909399; margin-top: 4px; }
.tc-unit { margin-left: 8px; color: #909399; font-size: 12px; }
</style>
