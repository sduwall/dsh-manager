<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { sessionDetail, sessionTimeline } from '@/api/session'
import type { OnlineSession, TimelineItem } from '@/types/api'
import StatusTag from '@/components/StatusTag.vue'
import IpTag from '@/components/IpTag.vue'
import { formatTime, formatDuration } from '@/utils/time'
import { usePagination } from '@/composables/usePagination'

const route = useRoute()
const router = useRouter()
const clientId = route.params.clientId as string
const loginTime = route.params.loginTime as string

const detail = ref<OnlineSession | null>(null)
const timeline = ref<TimelineItem[]>([])
const truncated = ref(false)
const loading = ref(false)
const exceptionVisible = ref(false)
const exceptionText = ref('')

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const res = await sessionTimeline(clientId, loginTime, p, s)
    timeline.value = res.list
    total.value = res.total
    truncated.value = res.truncated
  } finally {
    loading.value = false
  }
})

onMounted(async () => {
  try {
    detail.value = await sessionDetail(clientId, loginTime)
  } catch {
    ElMessage.warning('会话详情加载失败，请确认会话是否存在')
  }
  await load()
})

function showException(row: TimelineItem) {
  if (!row.exceptionInfo) return
  exceptionText.value = row.exceptionInfo
  exceptionVisible.value = true
}

function goBack() {
  void router.back()
}

/** 复制异常信息到剪贴板（在 script 中访问 navigator，模板无法直接引用全局对象） */
async function copyException() {
  try {
    await navigator.clipboard.writeText(exceptionText.value)
    ElMessage.success('已复制')
  } catch {
    ElMessage.error('复制失败，请手动选择内容复制')
  }
}
</script>

<template>
  <div>
    <el-page-header content="会话明细" @back="goBack" style="margin-bottom: 16px" />

    <el-card class="page-card" v-loading="!detail">
      <template #header>会话基本信息</template>
      <template v-if="detail">
        <el-descriptions :column="4" border>
          <el-descriptions-item label="客户端ID">{{ detail.clientId }}</el-descriptions-item>
          <el-descriptions-item label="API Key">{{ detail.apiKey || '-' }}</el-descriptions-item>
          <el-descriptions-item label="用户ID">{{ detail.userId ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="用户名">{{ detail.userName ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="部门">{{ detail.department ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="租户">{{ detail.tenantId ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="IP"><IpTag :ip="detail.userIp" /></el-descriptions-item>
          <el-descriptions-item label="版本">{{ detail.clientVersion ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态"><StatusTag :status="detail.status" /></el-descriptions-item>
          <el-descriptions-item label="登录时间">{{ formatTime(detail.loginTime) }}</el-descriptions-item>
          <el-descriptions-item label="关闭时间">{{ formatTime(detail.closeTime) }}</el-descriptions-item>
          <el-descriptions-item label="在线时长">{{ formatDuration(detail.onlineDuration) }}</el-descriptions-item>
          <el-descriptions-item label="末次心跳">{{ formatTime(detail.lastHeartbeatTime) }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </el-card>

    <el-card class="page-card">
      <template #header>上报时序（LOGIN → HEARTBEAT … → CLOSE/TIMEOUT/SUPERSEDED）</template>
      <el-alert
        v-if="truncated"
        type="warning"
        show-icon
        :closable="false"
        title="已达单会话最大返回条数上限，请缩小时间范围或查看原始会话"
        style="margin-bottom: 12px"
      />
      <el-table v-loading="loading" :data="timeline" border stripe>
        <el-table-column prop="reportType" label="上报类型" width="110">
          <template #default="{ row }">
            <el-tag :type="row.reportType === 'LOGIN' ? 'success' : row.reportType === 'CLOSE' ? 'info' : row.reportType === 'TIMEOUT' ? 'danger' : row.reportType === 'SUPERSEDED' ? 'warning' : 'primary'" size="small">
              {{ row.reportType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="上报时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.reportTime) }}</template>
        </el-table-column>
        <el-table-column label="服务端接收" min-width="180">
          <template #default="{ row }">{{ formatTime(row.serverTime, true) }}</template>
        </el-table-column>
        <el-table-column label="在线时长" min-width="100">
          <template #default="{ row }">{{ formatDuration(row.onlineDuration) }}</template>
        </el-table-column>
        <el-table-column label="IP" min-width="140">
          <template #default="{ row }"><IpTag :ip="row.userIp" /></template>
        </el-table-column>
        <el-table-column prop="clientVersion" label="版本" min-width="100" />
        <el-table-column prop="apiKey" label="API Key" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.apiKey || '-' }}</template>
        </el-table-column>
        <el-table-column label="异常信息" min-width="160">
          <template #default="{ row }">
            <span v-if="row.exceptionInfo" class="exception-link" @click="showException(row)">查看</span>
            <span v-else>-</span>
          </template>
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

    <el-dialog v-model="exceptionVisible" title="异常信息" width="640px">
      <pre class="exception-content">{{ exceptionText }}</pre>
      <template #footer>
        <el-button @click="exceptionVisible = false">关闭</el-button>
        <el-button type="primary" @click="copyException">
          复制
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.exception-link {
  color: #409eff;
  cursor: pointer;
}
.exception-content {
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 400px;
  overflow-y: auto;
  background: #f7f8fa;
  padding: 12px;
  border-radius: 4px;
  margin: 0;
  font-size: 13px;
}
</style>
