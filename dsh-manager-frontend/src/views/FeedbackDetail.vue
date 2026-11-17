<script setup lang="ts">
/**
 * 用户反馈详情页（/feedback/:id）。
 *
 * - 基本信息用 el-descriptions 平铺；意见内容与环境信息因可能较长，单独成块展示
 * - 支持在详情页直接流转处理状态，流转后就地刷新
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getFeedback, updateFeedbackStatus } from '@/api/feedback'
import type { FeedbackItem, FeedbackStatus } from '@/types/api'
import StarRating from '@/components/StarRating.vue'
import IpTag from '@/components/IpTag.vue'
import { formatTime } from '@/utils/time'
import { useAuthStore } from '@/stores/auth'

/** 反馈管理权限：状态流转与用户/IP 等字段仅管理员可见（与后端 feedback:manage 对齐） */
const authStore = useAuthStore()
const canManage = computed(() => authStore.can('feedback:manage'))

/** 处理状态选项（与后端 FeedbackStatus 枚举一致） */
const STATUS_OPTIONS: { value: FeedbackStatus; label: string; type: 'danger' | 'warning' | 'success' }[] = [
  { value: 'PENDING', label: '待处理', type: 'danger' },
  { value: 'PROCESSING', label: '处理中', type: 'warning' },
  { value: 'DONE', label: '已处理', type: 'success' },
]

const route = useRoute()
const router = useRouter()
const id = Number(route.params.id)

const detail = ref<FeedbackItem | null>(null)
const loading = ref(false)
const updating = ref(false)

const statusType = computed<'danger' | 'warning' | 'success' | 'info'>(
  () => STATUS_OPTIONS.find((item) => item.value === detail.value?.status)?.type ?? 'info',
)

/** 环境信息为 JSON 字符串，格式化后便于阅读；解析失败则原样展示 */
const envPretty = computed(() => {
  const raw = detail.value?.envInfo
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
})

onMounted(() => void loadDetail())

async function loadDetail(): Promise<void> {
  loading.value = true
  try {
    detail.value = await getFeedback(id)
  } catch {
    ElMessage.warning('反馈详情加载失败，请确认记录是否存在')
  } finally {
    loading.value = false
  }
}

async function onStatusChange(status: FeedbackStatus): Promise<void> {
  updating.value = true
  try {
    detail.value = await updateFeedbackStatus(id, status)
    ElMessage.success('状态已更新')
  } finally {
    updating.value = false
  }
}

function goBack(): void {
  void router.back()
}
</script>

<template>
  <div>
    <el-page-header content="反馈详情" @back="goBack" style="margin-bottom: 16px" />

    <el-card class="page-card" v-loading="loading">
      <template #header>
        <div class="card-header">
          <span class="card-title">反馈基本信息</span>
          <div class="header-actions">
            <el-tag :type="statusType" size="small" effect="light">
              {{ detail?.statusLabel || detail?.status || '-' }}
            </el-tag>
            <el-select v-if="canManage" :model-value="detail?.status" placeholder="流转状态" size="small"
                       style="width: 120px" :loading="updating" @change="onStatusChange">
              <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label"
                         :value="item.value" />
            </el-select>
          </div>
        </div>
      </template>

      <template v-if="detail">
        <el-descriptions :column="4" border>
          <el-descriptions-item label="反馈ID">{{ detail.id }}</el-descriptions-item>
          <el-descriptions-item label="评分" :span="2">
            <StarRating :model-value="detail.rating" readonly :size="16" />
          </el-descriptions-item>
          <el-descriptions-item label="评分说明">{{ detail.ratingLabel || '-' }}</el-descriptions-item>
          <el-descriptions-item label="问题类型" :span="2">{{ detail.issueTypeLabels || '-' }}</el-descriptions-item>
          <el-descriptions-item label="联系方式">{{ detail.contact || '-' }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.source === 'CLIENT' ? '客户端' : '管控台' }}</el-descriptions-item>
          <el-descriptions-item v-if="canManage" label="用户ID">{{ detail.userId || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="canManage" label="用户名">{{ detail.userName || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="canManage" label="部门">{{ detail.department || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="canManage" label="租户">{{ detail.tenantId || '-' }}</el-descriptions-item>
          <el-descriptions-item label="客户端版本">{{ detail.clientVersion || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="canManage" label="来源IP"><IpTag :ip="detail.ip" /></el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ formatTime(detail.createTime) }}</el-descriptions-item>
          <el-descriptions-item label="最近更新">{{ formatTime(detail.updateTime) }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </el-card>

    <el-card class="page-card">
      <template #header>意见内容</template>
      <pre v-if="detail?.content" class="long-text">{{ detail.content }}</pre>
      <el-empty v-else description="用户未填写文字内容" :image-size="60" />
    </el-card>

    <el-card class="page-card">
      <template #header>环境信息</template>
      <pre v-if="envPretty" class="long-text">{{ envPretty }}</pre>
      <el-empty v-else description="未提交环境信息" :image-size="60" />
    </el-card>
  </div>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}
.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.long-text {
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 320px;
  overflow-y: auto;
  background: #f7f8fa;
  padding: 12px;
  border-radius: 4px;
  margin: 0;
  font-size: 13px;
  line-height: 1.8;
}
</style>
