<script setup lang="ts">
/**
 * 用户反馈详情页（/feedback/:id）。
 *
 * - 基本信息用 el-descriptions 平铺；意见内容与环境信息因可能较长，单独成块展示
 * - 「沟通记录」按时间正序展示完整对话流：用户追评 / 管理员回复 / 状态流转轨迹
 * - 管理员可在详情页直接流转状态、发送回复；回复时若仍为待处理会自动接单
 * - 非管理员只读，不能回复也不能流转（后端同样校验）
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchFeedbackAttachmentUrl, getFeedback, replyFeedback, updateFeedbackStatus } from '@/api/feedback'
import type { FeedbackItem, FeedbackReply, FeedbackStatus } from '@/types/api'
import StarRating from '@/components/StarRating.vue'
import IpTag from '@/components/IpTag.vue'
import { formatTime } from '@/utils/time'
import { useAuthStore } from '@/stores/auth'

/** 反馈管理权限：状态流转、回复与用户/IP 等字段仅管理员可见（与后端 feedback:manage 对齐） */
const authStore = useAuthStore()
const canManage = computed(() => authStore.can('feedback:manage'))

/** 处理状态选项（与后端 FeedbackStatus 有限状态机一致） */
const STATUS_OPTIONS: { value: FeedbackStatus; label: string; type: 'danger' | 'warning' | 'success' }[] = [
  { value: 'PENDING', label: '待处理', type: 'danger' },
  { value: 'PROCESSING', label: '处理中', type: 'warning' },
  { value: 'DONE', label: '已处理', type: 'success' },
]

/** 当前状态允许流转到的目标（与后端 FeedbackStatus.targets() 对齐，避免点了被拒） */
const ALLOWED_NEXT: Record<FeedbackStatus, FeedbackStatus[]> = {
  PENDING: ['PROCESSING', 'DONE'],
  PROCESSING: ['PENDING', 'DONE'],
  DONE: ['PROCESSING'],
}

const route = useRoute()
const router = useRouter()
const id = Number(route.params.id)

const detail = ref<FeedbackItem | null>(null)
const loading = ref(false)
const updating = ref(false)
const replyContent = ref('')
const sending = ref(false)
/** 附件下载后的 object URL（key=附件ID），<img> 直接展示，避免 Bearer 头缺失 */
const attachmentUrls = ref<Record<number, string>>({})
/** 已创建的 object URL 句柄：每次刷新详情/卸载页面都要释放，否则回复一次泄漏一批 */
let attachmentObjectUrls: string[] = []

function releaseAttachmentUrls(): void {
  attachmentObjectUrls.forEach((url) => URL.revokeObjectURL(url))
  attachmentObjectUrls = []
  attachmentUrls.value = {}
}

onBeforeUnmount(releaseAttachmentUrls)

const statusType = computed<'danger' | 'warning' | 'success' | 'info'>(
  () => STATUS_OPTIONS.find((item) => item.value === detail.value?.status)?.type ?? 'info',
)

const statusOptions = computed(() => {
  const current = (detail.value?.status || '') as FeedbackStatus
  const allowed = ALLOWED_NEXT[current] ?? []
  return STATUS_OPTIONS.filter((item) => item.value === current || allowed.includes(item.value))
})

/** 沟通记录：用户原始反馈作为第 0 条，后面接对话流 */
const timeline = computed<FeedbackReply[]>(() => {
  const first: FeedbackReply = {
    id: 0,
    feedbackId: id,
    senderType: 'USER',
    senderName: detail.value?.userName || '用户',
    content: detail.value?.content || '（未填写文字内容）',
    mine: false,
    createTime: detail.value?.createTime,
  }
  return [first, ...(detail.value?.replies || [])]
})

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
    const next = await getFeedback(id)
    // 逐张下载截图（单张失败不阻断详情）。刷新前先释放上一批，避免内存泄漏。
    releaseAttachmentUrls()
    const urls: Record<number, string> = {}
    for (const att of next?.attachments || []) {
      try {
        const url = await fetchFeedbackAttachmentUrl(att.id)
        urls[att.id] = url
        attachmentObjectUrls.push(url)
      } catch {
        // 单张图片加载失败不阻断
      }
    }
    detail.value = next
    attachmentUrls.value = urls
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

async function onReply(): Promise<void> {
  const text = replyContent.value.trim()
  if (!text) {
    ElMessage.warning('请输入回复内容')
    return
  }
  sending.value = true
  try {
    await replyFeedback(id, text)
    replyContent.value = ''
    await loadDetail()
    ElMessage.success('回复已发送')
  } finally {
    sending.value = false
  }
}

function replyClass(row: FeedbackReply): string {
  if (row.senderType === 'SYSTEM') return 'timeline-system'
  return row.senderType === 'ADMIN' ? 'timeline-admin' : 'timeline-user'
}

function senderLabel(row: FeedbackReply): string {
  if (row.senderType === 'SYSTEM') return '系统'
  if (row.senderType === 'ADMIN') return row.senderName || '管理员'
  return row.senderName || '用户'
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
              <el-option v-for="item in statusOptions" :key="item.value" :label="item.label"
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
          <el-descriptions-item label="反馈类型">
            <el-tag v-if="detail.feedbackTypeLabel" size="small" effect="plain">{{ detail.feedbackTypeLabel }}</el-tag>
            <span v-else>-</span>
          </el-descriptions-item>
          <el-descriptions-item label="严重程度">
            <el-tag v-if="detail.severityLabel" size="small"
              :type="detail.severity === 'BLOCKER' ? 'danger' : detail.severity === 'MAJOR' ? 'warning' : 'info'"
              effect="plain">{{ detail.severityLabel }}</el-tag>
            <span v-else>-</span>
          </el-descriptions-item>
          <el-descriptions-item label="模块/页面">{{ detail.modulePath || '-' }}</el-descriptions-item>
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

    <!-- 截图附件：点击放大预览 -->
    <el-card v-if="detail?.attachments?.length" class="page-card">
      <template #header>
        <div class="card-header">
          <span class="card-title">问题截图（{{ detail.attachments.length }}）</span>
        </div>
      </template>
      <div class="attachment-grid">
        <el-image v-for="att in detail.attachments" :key="att.id"
          :src="attachmentUrls[att.id] || ''"
          :preview-src-list="detail.attachments.map((a) => attachmentUrls[a.id]).filter(Boolean)"
          fit="cover" class="attachment-thumb"
          :alt="att.fileName">
          <template #error><div class="attachment-fallback">图片加载失败</div></template>
        </el-image>
      </div>
    </el-card>

    <!-- 沟通记录：聊天记录式对话流 -->
    <el-card class="page-card">
      <template #header>
        <div class="card-header">
          <span class="card-title">沟通记录（{{ timeline.length }}）</span>
          <small class="timeline-hint">用户反馈、管理员回复与状态变更按时间顺序完整留痕</small>
        </div>
      </template>
      <div class="timeline">
        <div v-for="row in timeline" :key="row.id" class="timeline-row" :class="replyClass(row)">
          <div class="timeline-avatar" aria-hidden="true">
            {{ row.senderType === 'SYSTEM' ? '系' : row.senderType === 'ADMIN' ? '管' : '用' }}
          </div>
          <div class="timeline-bubble">
            <div class="timeline-meta">
              <strong>{{ senderLabel(row) }}</strong>
              <span>{{ formatTime(row.createTime) }}</span>
              <el-tag v-if="row.senderType === 'SYSTEM'" size="small" type="info" effect="plain">状态轨迹</el-tag>
            </div>
            <pre class="timeline-content">{{ row.content }}</pre>
          </div>
        </div>
      </div>
      <div v-if="canManage" class="reply-box">
        <el-input v-model="replyContent" type="textarea" :rows="3" maxlength="500" show-word-limit
                  placeholder="输入回复内容，用户将在客户端「我的反馈」中看到"
                  :disabled="sending" @keyup.ctrl.enter="onReply" />
        <div class="reply-actions">
          <small> Ctrl + Enter 快捷发送</small>
          <el-button type="primary" :loading="sending" :disabled="!replyContent.trim()" @click="onReply">
            发送回复
          </el-button>
        </div>
      </div>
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
.timeline-hint {
  color: #909399;
  font-size: 12px;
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

/* 沟通记录：左右气泡对齐，系统轨迹居中弱化 */
.timeline {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 4px 0;
}
.timeline-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  max-width: 82%;
}
.timeline-admin {
  align-self: flex-end;
  flex-direction: row-reverse;
}
.timeline-system {
  align-self: center;
  max-width: 100%;
}
.timeline-avatar {
  flex: 0 0 32px;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
  background: #409eff;
}
.timeline-admin .timeline-avatar { background: #67c23a; }
.timeline-system .timeline-avatar { background: #c0c4cc; }
.timeline-bubble {
  flex: 1;
  min-width: 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f4f6fb;
}
.timeline-admin .timeline-bubble { background: #ecf9ec; }
.timeline-system .timeline-bubble {
  background: #f7f8fa;
  border: 1px dashed #dcdfe6;
  padding: 6px 12px;
}
.timeline-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 12px;
  color: #909399;
}
.timeline-meta strong { color: #303133; }
.timeline-content {
  white-space: pre-wrap;
  word-break: break-all;
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: #303133;
}
.reply-box {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid #ebeef5;
}
.reply-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}
.reply-actions small { color: #909399; }
.attachment-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.attachment-thumb {
  width: 120px;
  height: 120px;
  border-radius: 8px;
  border: 1px solid #ebeef5;
  background: #fafafa;
  cursor: zoom-in;
}
.attachment-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: #909399;
  font-size: 12px;
}
</style>
