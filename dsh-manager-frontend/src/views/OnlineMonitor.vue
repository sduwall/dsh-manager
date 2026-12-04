<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listOnline, onlineSummary, type OnlineQueryParams } from '@/api/session'
import type { OnlineSession, OnlineSummary } from '@/types/api'
import StatusTag from '@/components/StatusTag.vue'
import IpTag from '@/components/IpTag.vue'
import { formatTime, formatDuration } from '@/utils/time'
import { usePagination } from '@/composables/usePagination'
import { usePolling } from '@/composables/usePolling'
import { useGeneralSettingStore } from '@/stores/generalSetting'

const router = useRouter()

const loading = ref(false)
const list = ref<OnlineSession[]>([])
const summary = ref<OnlineSummary | null>(null)

const filters = reactive<OnlineQueryParams>({
  clientId: '',
  apiKey: '',
  userId: '',
  userName: '',
  department: '',
  tenantId: '',
  clientVersion: '',
  userIp: '',
  status: 'ONLINE', // 默认在线；可选 全部/已关闭/超时 查看历史会话
})

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const res = await listOnline({ ...filters, page: p, size: s })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
})

async function loadSummary() {
  try {
    summary.value = await onlineSummary()
  } catch {
    // 错误提示已由 request 拦截器处理
  }
}

function refresh() {
  void load()
  void loadSummary()
}

// 轮询周期取「通用配置」下发值（秒），未配置时兜底 30s
const polling = usePolling(refresh, useGeneralSettingStore().refreshInterval * 1000, false)

/** 解包 active ref（模板中嵌套对象属性不会自动解包） */
const pollingActive = computed(() => polling.active.value)

// 默认不启动轮询，仅加载一次数据，由用户手动开启
onMounted(() => {
  void load()
  void loadSummary()
})

function onSearch() {
  page.value = 1
  void load()
}

function onReset() {
  Object.assign(filters, { clientId: '', apiKey: '', userId: '', userName: '', department: '', tenantId: '', clientVersion: '', userIp: '', status: 'ONLINE' })
  page.value = 1
  void load()
}

/** 是否"在线"视图（显示在线概览卡片；其他状态视图显示历史会话） */
const isOnlineView = () => filters.status === '' || filters.status === 'ONLINE'
const tableTitle = () => (filters.status === 'ONLINE' ? `在线会话（${total.value}）` : `会话列表（${total.value}）`)

function goDetail(row: OnlineSession) {
  void router.push({ name: 'session-detail', params: { clientId: row.clientId, loginTime: row.loginTime } })
}
</script>

<template>
  <div>
    <el-card v-if="isOnlineView()" class="page-card">
      <template #header>在线概览</template>
      <el-row :gutter="16">
        <el-col :span="6">
          <el-statistic title="在线总数" :value="summary?.onlineTotal ?? '-'" />
        </el-col>
        <el-col :span="6">
          <div class="stat-block">
            <div class="stat-title">按租户</div>
            <el-tag v-for="t in summary?.byTenant ?? []" :key="t.key" size="small" class="stat-tag">
              {{ t.key }}: {{ t.count }}
            </el-tag>
            <span v-if="!summary?.byTenant?.length" class="stat-empty">暂无</span>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="stat-block">
            <div class="stat-title">按部门</div>
            <el-tag v-for="d in summary?.byDepartment ?? []" :key="d.key" size="small" class="stat-tag">
              {{ d.key }}: {{ d.count }}
            </el-tag>
            <span v-if="!summary?.byDepartment?.length" class="stat-empty">暂无</span>
          </div>
        </el-col>
        <el-col :span="6">
          <div class="stat-block">
            <div class="stat-title">按版本</div>
            <el-tag v-for="v in summary?.byVersion ?? []" :key="v.key" size="small" class="stat-tag">
              {{ v.key }}: {{ v.count }}
            </el-tag>
            <span v-if="!summary?.byVersion?.length" class="stat-empty">暂无</span>
          </div>
        </el-col>
      </el-row>
    </el-card>

    <el-card class="page-card">
      <template #header>
        <div class="table-header">
          <span>{{ tableTitle() }}</span>
          <div>
            <el-tag :type="pollingActive ? 'success' : 'info'" size="small" effect="plain" style="margin-right: 8px">
              {{ pollingActive ? '轮询中' : '未轮询' }}
            </el-tag>
            <el-button size="small" @click="polling.toggle()">
              {{ pollingActive ? '停止轮询' : '开启轮询' }}
            </el-button>
            <el-button size="small" type="primary" :loading="loading" @click="refresh">刷新</el-button>
          </div>
        </div>
      </template>

      <div class="filter-bar">
        <el-select v-model="filters.status" style="width: 120px" @change="onSearch">
          <el-option label="全部" value="" />
          <el-option label="在线" value="ONLINE" />
          <el-option label="已关闭" value="CLOSED" />
          <el-option label="已接续" value="SUPERSEDED" />
          <el-option label="超时" value="TIMEOUT" />
        </el-select>
        <el-input v-model="filters.clientId" placeholder="客户端ID" clearable style="width: 150px" />
        <el-input v-model="filters.apiKey" placeholder="API Key" clearable style="width: 150px" />
        <el-input v-model="filters.userId" placeholder="用户ID" clearable style="width: 150px" />
        <el-input v-model="filters.userName" placeholder="用户名" clearable style="width: 150px" />
        <el-input v-model="filters.department" placeholder="部门" clearable style="width: 150px" />
        <el-input v-model="filters.tenantId" placeholder="租户ID" clearable style="width: 150px" />
        <el-input v-model="filters.clientVersion" placeholder="版本号" clearable style="width: 130px" />
        <el-input v-model="filters.userIp" placeholder="IP" clearable style="width: 150px" />
        <el-button type="primary" @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="list" border stripe @row-click="goDetail">
        <el-table-column prop="clientId" label="客户端ID" min-width="140" show-overflow-tooltip />
        <el-table-column prop="apiKey" label="API Key" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.apiKey || '-' }}</template>
        </el-table-column>
        <el-table-column prop="userId" label="用户ID" min-width="110" />
        <el-table-column prop="userName" label="用户名" min-width="110" />
        <el-table-column prop="department" label="部门" min-width="120" />
        <el-table-column prop="tenantId" label="租户" min-width="100" />
        <el-table-column label="IP" min-width="140">
          <template #default="{ row }"><IpTag :ip="row.userIp" /></template>
        </el-table-column>
        <el-table-column prop="clientVersion" label="版本" min-width="100" />
        <el-table-column label="登录时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
        </el-table-column>
        <el-table-column label="在线时长" min-width="110">
          <template #default="{ row }">{{ formatDuration(row.onlineDuration) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="末次心跳" min-width="170">
          <template #default="{ row }">{{ formatTime(row.lastHeartbeatTime) }}</template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next"
        style="margin-top: 12px; justify-content: flex-end"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      />
    </el-card>
  </div>
</template>

<style scoped>
.table-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.stat-block {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.stat-title {
  font-size: 13px;
  color: #909399;
  margin-bottom: 4px;
}
.stat-tag {
  margin: 0 4px 4px 0;
}
.stat-empty {
  color: #c0c4cc;
  font-size: 13px;
}
</style>
