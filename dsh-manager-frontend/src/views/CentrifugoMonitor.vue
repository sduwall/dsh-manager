<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  centrifugoInfo,
  centrifugoChannels,
  centrifugoPresence,
  centrifugoPublish,
  centrifugoDisconnect,
  type CentrifugoInfo,
  type CentrifugoChannels,
  type CentrifugoPresence,
  type CentrifugoClient,
} from '@/api/centrifugo'
import { useAuthStore } from '@/stores/auth'
import { formatDuration } from '@/utils/time'

/**
 * 实时通道运维：Centrifugo 节点概览 / 频道 / 在线连接的只读观测 + 手动干预。
 * 三个 tab 顺序在各处保持一致：概览 → 频道 → 在线连接。
 * 写操作需要 centrifugo:manage 权限，按钮无权限时不展示。
 */
const auth = useAuthStore()
const canManage = computed(() => auth.can('centrifugo:manage'))

const activeTab = ref('overview')
const loading = ref(false)

const info = ref<CentrifugoInfo | null>(null)
const channelsData = ref<CentrifugoChannels | null>(null)
const presenceData = ref<CentrifugoPresence | null>(null)

/** 在线连接 tab 的频道选择，默认选目录变更频道 */
const presenceChannel = ref('dsh:capability:catalog')
const channelOptions = computed(() => {
  const names = channelsData.value?.channels.map((c) => c.name) ?? []
  if (presenceChannel.value && !names.includes(presenceChannel.value)) {
    names.unshift(presenceChannel.value)
  }
  return names
})

const disabledHint = computed(() =>
  (info.value && !info.value.enabled) ? '实时通道未配置，仅展示占位；业务仍靠启动拉取 + 定时兜底。' : '')

async function loadInfo() {
  try {
    info.value = await centrifugoInfo()
  } catch {
    // 错误提示由 request 拦截器统一处理
  }
}

async function loadChannels() {
  try {
    channelsData.value = await centrifugoChannels()
  } catch {
    // 同上
  }
}

async function loadPresence() {
  if (!presenceChannel.value) return
  loading.value = true
  try {
    presenceData.value = await centrifugoPresence(presenceChannel.value)
  } catch {
    // 同上
  } finally {
    loading.value = false
  }
}

function refresh() {
  void loadInfo()
  void loadChannels()
  void loadPresence()
}

onMounted(refresh)

// 在线连接是实时快照：客户端可能在页面挂载后才连上/订阅完成。
// 因此切到「在线连接」tab 时立即重拉一次，并在该 tab 激活期间定时刷新；
// 离开 tab 即停，避免无意义请求。
const PRESENCE_POLL_MS = 15000
let presenceTimer: number | undefined

function stopPresencePolling() {
  if (presenceTimer !== undefined) {
    window.clearInterval(presenceTimer)
    presenceTimer = undefined
  }
}

function pollPresence() {
  if (document.hidden) return // 页面在后台时不发请求
  void loadPresence()
}

function onVisibilityChange() {
  // 从后台切回前台且停留在「在线连接」tab 时，立即补拉一次。
  if (!document.hidden && activeTab.value === 'presence') void loadPresence()
}

watch(activeTab, (tab) => {
  stopPresencePolling()
  if (tab === 'presence') {
    void loadPresence()
    presenceTimer = window.setInterval(pollPresence, PRESENCE_POLL_MS)
  }
})

document.addEventListener('visibilitychange', onVisibilityChange)
onUnmounted(() => {
  stopPresencePolling()
  document.removeEventListener('visibilitychange', onVisibilityChange)
})

// ===== 在线连接详情：主表只留核心列，点「详情」看全部字段 =====
const detailVisible = ref(false)
const detailRow = ref<CentrifugoClient | null>(null)
function openDetail(row: CentrifugoClient) {
  detailRow.value = row
  detailVisible.value = true
}

// ===== 写操作：均二次确认 =====

async function onPublish() {
  try {
    const { value } = await ElMessageBox.prompt(
      '输入要发布的 JSON 数据（将推送到所选频道，客户端收到后会刷新目录）',
      '手动发布消息',
      {
        confirmButtonText: '发布',
        cancelButtonText: '取消',
        inputValue: '{"eventType":"UPDATED","capCode":"","capType":"PLUGIN","version":""}',
        inputValidator: (v) => {
          try {
            JSON.parse(v)
            return true
          } catch {
            return '请输入合法 JSON'
          }
        },
      },
    )
    const data = JSON.parse(value) as Record<string, unknown>
    await centrifugoPublish(presenceChannel.value, data)
    ElMessage.success('已发布')
  } catch (err) {
    if (err !== 'cancel' && err !== 'close') {
      // 失败由拦截器提示
    }
  }
}

async function onDisconnect(row: { user: string; client: string }) {
  try {
    await ElMessageBox.confirm(
      `断开连接 ${row.client}（用户 ${row.user}）？客户端会立即重连。`,
      '断开连接',
      { confirmButtonText: '断开', cancelButtonText: '取消', type: 'warning' },
    )
    await centrifugoDisconnect(row.user, row.client)
    ElMessage.success('已断开')
    void loadPresence()
  } catch (err) {
    if (err !== 'cancel' && err !== 'close') {
      // 失败由拦截器提示
    }
  }
}
</script>

<template>
  <div>
    <el-alert v-if="disabledHint" :title="disabledHint" type="warning" :closable="false" show-icon class="page-card" />

    <el-card class="page-card">
      <template #header>
        <div class="table-header">
          <span>实时通道运维</span>
          <div class="header-actions">
            <el-button size="small" type="primary" :loading="loading" @click="refresh">刷新</el-button>
          </div>
        </div>
      </template>

      <el-tabs v-model="activeTab">
        <!-- tab 1：概览 -->
        <el-tab-pane label="概览" name="overview">
          <el-row :gutter="16">
            <el-col :span="6">
              <el-statistic title="节点数" :value="info?.nodeCount ?? '-'" />
            </el-col>
            <el-col :span="6">
              <el-statistic title="在线连接" :value="info?.numClients ?? '-'" />
            </el-col>
            <el-col :span="6">
              <el-statistic title="在线用户" :value="info?.numUsers ?? '-'" />
            </el-col>
            <el-col :span="6">
              <el-statistic title="活跃频道" :value="info?.numChannels ?? '-'" />
            </el-col>
          </el-row>
          <el-table :data="info?.nodes ?? []" border stripe style="margin-top: 16px" size="small">
            <el-table-column prop="name" label="节点" min-width="160" show-overflow-tooltip />
            <el-table-column prop="version" label="版本" min-width="120" />
            <el-table-column prop="numClients" label="连接数" width="100" />
            <el-table-column prop="numUsers" label="用户数" width="100" />
            <el-table-column prop="numChannels" label="频道数" width="100" />
            <el-table-column label="运行时长" width="140">
              <template #default="{ row }">{{ formatDuration(row.uptime) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- tab 2：频道 -->
        <el-tab-pane label="频道" name="channels">
          <el-table :data="channelsData?.channels ?? []" border stripe size="small">
            <el-table-column prop="name" label="频道" min-width="260" show-overflow-tooltip />
            <el-table-column prop="numClients" label="订阅连接数" width="140" />
            <el-table-column label="操作" width="140" fixed="right">
              <template #default="{ row }">
                <el-button size="small" @click="presenceChannel = row.name; activeTab = 'presence'; loadPresence()">
                  查看在线
                </el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="tab-footer">共 {{ channelsData?.total ?? 0 }} 个频道</div>
        </el-tab-pane>

        <!-- tab 3：在线连接 -->
        <el-tab-pane label="在线连接" name="presence">
          <div class="filter-bar">
            <el-select v-model="presenceChannel" style="width: 280px" filterable allow-create @change="loadPresence">
              <el-option v-for="name in channelOptions" :key="name" :label="name" :value="name" />
            </el-select>
            <el-button size="small" type="primary" :loading="loading" @click="loadPresence">查询</el-button>
            <el-button v-if="canManage" size="small" type="warning" @click="onPublish">发布消息</el-button>
          </div>
          <el-table v-loading="loading" :data="presenceData?.clients ?? []" border stripe size="small">
            <el-table-column label="用户名称" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.userName || row.user || '-' }}</template>
            </el-table-column>
            <el-table-column label="客户端" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.clientName || '-' }}</template>
            </el-table-column>
            <el-table-column label="IP" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.clientIp || '-' }}</template>
            </el-table-column>
            <el-table-column label="Profile" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">{{ row.clientProfile || '-' }}</template>
            </el-table-column>
            <el-table-column label="工作台" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.clientWorkspace || '普通模式' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button size="small" @click="openDetail(row)">详情</el-button>
                <el-button v-if="canManage" size="small" type="danger" @click="onDisconnect(row)">断开</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="tab-footer">共 {{ presenceData?.total ?? 0 }} 条在线连接</div>
        </el-tab-pane>
      </el-tabs>

      <!-- 在线连接详情：展示全部字段（含版本 / MAC / sub / 连接 ID） -->
      <el-dialog v-model="detailVisible" title="连接详情" width="560px" destroy-on-close>
        <el-descriptions v-if="detailRow" :column="1" border size="small">
          <el-descriptions-item label="用户名称">{{ detailRow.userName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="用户 (sub)">{{ detailRow.user || '-' }}</el-descriptions-item>
          <el-descriptions-item label="客户端">{{ detailRow.clientName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="版本">{{ detailRow.clientVersion || '-' }}</el-descriptions-item>
          <el-descriptions-item label="IP">{{ detailRow.clientIp || '-' }}</el-descriptions-item>
          <el-descriptions-item label="MAC">{{ detailRow.clientMac || '-' }}</el-descriptions-item>
          <el-descriptions-item label="Profile">{{ detailRow.clientProfile || '-' }}</el-descriptions-item>
          <el-descriptions-item label="工作台">{{ detailRow.clientWorkspace || '普通模式' }}</el-descriptions-item>
          <el-descriptions-item label="连接 ID">{{ detailRow.client || '-' }}</el-descriptions-item>
        </el-descriptions>
        <template #footer>
          <el-button size="small" @click="detailVisible = false">关闭</el-button>
        </template>
      </el-dialog>
    </el-card>
  </div>
</template>

<style scoped>
.table-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.header-actions {
  display: flex;
  gap: 8px;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.tab-footer {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  text-align: right;
}
</style>
