<script setup lang="ts">
/**
 * 反馈会话页（/feedback/conversations）：双 Tab 查看反馈回复与用户会话。
 *
 * - Tab1「回复流水」：一条对话消息一行，带所属反馈摘要（评分/状态/提交人/正文），
 *   支持与反馈列表相同的筛选维度 + 消息类型，点反馈 ID 跳详情页看完整上下文。
 * - Tab2「用户会话」：左侧按 user_id 聚合的用户列表（反馈数/回复数/最近互动），
 *   右侧把该用户全部反馈与回复合并成一条时间线（聊天式），可针对某条反馈直接回复。
 * - 两个 Tab 共用顶部筛选栏与同一份查询条件，切换不丢失筛选。
 *
 * 仅 feedback:manage 管理员可见（后端 users / user-timeline 接口同样强制权限）。
 */
import { onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getUserTimeline,
  listFeedbackUsers,
  listReplyFlow,
  replyFeedback,
} from '@/api/feedback'
import type {
  FeedbackQueryParams,
  FeedbackReplyRow,
  FeedbackTimelineMessage,
  FeedbackUserAgg,
} from '@/types/api'
import StarRating from '@/components/StarRating.vue'
import TimerangePicker from '@/components/TimerangePicker.vue'
import { formatTime } from '@/utils/time'

const router = useRouter()

const STATUS_OPTIONS = [
  { value: 'PENDING', label: '待处理' },
  { value: 'PROCESSING', label: '处理中' },
  { value: 'DONE', label: '已处理' },
]
const RATING_OPTIONS = [
  { value: 5, label: '5 星 超级赞' },
  { value: 4, label: '4 星 满意' },
  { value: 3, label: '3 星 一般般' },
  { value: 2, label: '2 星 不满意' },
  { value: 1, label: '1 星 很糟糕' },
]
const SENDER_OPTIONS = [
  { value: 'USER', label: '用户追评' },
  { value: 'ADMIN', label: '管理员回复' },
  { value: 'SYSTEM', label: '状态轨迹' },
]
const SOURCE_OPTIONS = [
  { value: 'WEB', label: '管控台' },
  { value: 'CLIENT', label: '客户端' },
]

const activeTab = ref<'flow' | 'conversation'>('flow')

// ── 共用筛选条件 ─────────────────────────────────────────────
const range = ref<[string, string] | null>(null)
const advancedOpen = ref(false)
const filters = reactive({
  senderType: undefined as 'USER' | 'ADMIN' | 'SYSTEM' | undefined,
  rating: undefined as number | undefined,
  status: undefined as string | undefined,
  source: undefined as string | undefined,
  keyword: '',
  userId: '',
  userName: '',
  replyUserId: '',
  replyKeyword: '',
})

function buildParams(page: number, size: number): FeedbackQueryParams {
  return {
    page,
    size,
    senderType: filters.senderType,
    rating: filters.rating,
    status: filters.status,
    source: filters.source,
    keyword: filters.keyword.trim() || undefined,
    userId: filters.userId.trim() || undefined,
    userName: filters.userName.trim() || undefined,
    replyUserId: filters.replyUserId.trim() || undefined,
    replyKeyword: filters.replyKeyword.trim() || undefined,
    startTime: range.value?.[0],
    endTime: range.value?.[1],
  }
}

function resetFilters(): void {
  filters.senderType = undefined
  filters.rating = undefined
  filters.status = undefined
  filters.source = undefined
  filters.keyword = ''
  filters.userId = ''
  filters.userName = ''
  filters.replyUserId = ''
  filters.replyKeyword = ''
  range.value = null
}

// ── Tab1 回复流水 ────────────────────────────────────────────
const flowLoading = ref(false)
const flowList = ref<FeedbackReplyRow[]>([])
const flowTotal = ref(0)
const flowPage = ref(1)
const flowSize = ref(10)

async function loadFlow(): Promise<void> {
  flowLoading.value = true
  try {
    const res = await listReplyFlow(buildParams(flowPage.value, flowSize.value))
    flowList.value = res.list
    flowTotal.value = res.total
  } finally {
    flowLoading.value = false
  }
}

function onFlowSearch(): void {
  flowPage.value = 1
  void loadFlow()
}

function senderLabel(type: string): string {
  return SENDER_OPTIONS.find((o) => o.value === type)?.label || type
}

function goDetail(feedbackId: number): void {
  void router.push({ name: 'feedback-detail', params: { id: feedbackId } })
}

// ── Tab2 用户会话 ────────────────────────────────────────────
const userLoading = ref(false)
const userList = ref<FeedbackUserAgg[]>([])
const userTotal = ref(0)
const userPage = ref(1)
const userSize = ref(10)
const selectedUserId = ref<string | null>(null)

const timelineLoading = ref(false)
const timeline = ref<FeedbackTimelineMessage[]>([])
const selectedFeedbackId = ref<number | null>(null)
const replyContent = ref('')
const sending = ref(false)

async function loadUsers(): Promise<void> {
  userLoading.value = true
  try {
    const res = await listFeedbackUsers(buildParams(userPage.value, userSize.value))
    userList.value = res.list
    userTotal.value = res.total
    // 默认选第一个用户，尽量不空屏
    if (!selectedUserId.value && res.list.length > 0) {
      await selectUser(res.list[0].userId)
    } else if (selectedUserId.value && !res.list.some((u) => u.userId === selectedUserId.value)) {
      // 当前用户在筛选后已不在列表 → 清空时间线
      selectedUserId.value = null
      timeline.value = []
    }
  } finally {
    userLoading.value = false
  }
}

function onUserSearch(): void {
  userPage.value = 1
  selectedUserId.value = null
  void loadUsers()
}

async function selectUser(userId: string): Promise<void> {
  selectedUserId.value = userId
  selectedFeedbackId.value = null
  replyContent.value = ''
  await loadTimeline()
}

async function loadTimeline(): Promise<void> {
  if (!selectedUserId.value) {
    timeline.value = []
    return
  }
  timelineLoading.value = true
  try {
    timeline.value = await getUserTimeline(selectedUserId.value)
  } finally {
    timelineLoading.value = false
  }
}

/** 点消息选中其反馈，作为回复目标 */
function pickMessage(msg: FeedbackTimelineMessage): void {
  selectedFeedbackId.value = msg.feedbackId
}

function msgClass(msg: FeedbackTimelineMessage): string {
  if (msg.senderType === 'SYSTEM') return 'conv-system'
  if (msg.senderType === 'ADMIN') return 'conv-admin'
  return 'conv-user'
}

function senderLabelFor(msg: FeedbackTimelineMessage): string {
  if (msg.senderType === 'SYSTEM') return '系统'
  if (msg.senderType === 'ADMIN') return msg.senderName || '管理员'
  return msg.senderName || '用户'
}

async function onReplyInConversation(): Promise<void> {
  const text = replyContent.value.trim()
  if (!text) {
    ElMessage.warning('请输入回复内容')
    return
  }
  if (selectedFeedbackId.value == null) {
    ElMessage.warning('请先点选一条消息，确定要回复哪条反馈')
    return
  }
  sending.value = true
  try {
    await replyFeedback(selectedFeedbackId.value, text)
    replyContent.value = ''
    await Promise.all([loadTimeline(), loadUsers()])
    ElMessage.success('回复已发送')
  } finally {
    sending.value = false
  }
}

// ── 切换 Tab / 筛选触发 ──────────────────────────────────────
watch(activeTab, (tab) => {
  if (tab === 'flow') void loadFlow()
  else void loadUsers()
})

function onSearch(): void {
  if (activeTab.value === 'flow') onFlowSearch()
  else onUserSearch()
}

function onReset(): void {
  resetFilters()
  onSearch()
}

onMounted(() => void loadFlow())
</script>

<template>
  <div>
    <el-page-header content="反馈会话" style="margin-bottom: 16px" @back="() => router.back()" />

    <!-- 共用筛选栏 -->
    <el-card class="page-card">
      <div class="filter-bar">
        <TimerangePicker v-model="range" @change="onSearch" />
        <el-select v-model="filters.senderType" placeholder="消息类型" clearable style="width: 130px"
                   @change="onSearch">
          <el-option v-for="item in SENDER_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.rating" placeholder="评分" clearable style="width: 130px" @change="onSearch">
          <el-option v-for="item in RATING_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.status" placeholder="处理状态" clearable style="width: 120px" @change="onSearch">
          <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.source" placeholder="来源" clearable style="width: 110px" @change="onSearch">
          <el-option v-for="item in SOURCE_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input v-model="filters.keyword" placeholder="内容 / 用户名" clearable style="width: 190px"
                  @keyup.enter="onSearch" />
        <el-button type="primary" :loading="flowLoading || userLoading" @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
        <el-button link type="primary" @click="advancedOpen = !advancedOpen">
          {{ advancedOpen ? '收起筛选' : '更多筛选' }}
        </el-button>
      </div>
      <div v-if="advancedOpen" class="filter-bar advanced">
        <el-input v-model="filters.userId" placeholder="用户 ID" clearable style="width: 180px"
                  @keyup.enter="onSearch" />
        <el-input v-model="filters.userName" placeholder="用户名" clearable style="width: 160px"
                  @keyup.enter="onSearch" />
        <el-input v-model="filters.replyUserId" placeholder="回复人 ID" clearable style="width: 180px"
                  @keyup.enter="onSearch" />
        <el-input v-model="filters.replyKeyword" placeholder="回复内容关键词" clearable style="width: 190px"
                  @keyup.enter="onSearch" />
      </div>
    </el-card>

    <el-card class="page-card">
      <el-tabs v-model="activeTab">
        <!-- Tab1 回复流水 -->
        <el-tab-pane label="回复流水" name="flow">
          <el-table :data="flowList" v-loading="flowLoading" stripe border style="width: 100%">
            <el-table-column label="消息类型" width="110">
              <template #default="{ row }">
                <el-tag :type="row.senderType === 'ADMIN' ? 'success' : row.senderType === 'SYSTEM' ? 'info' : 'primary'"
                        size="small" effect="light">{{ senderLabel(row.senderType) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="发送人" width="140">
              <template #default="{ row }">{{ row.senderName || '-' }}</template>
            </el-table-column>
            <el-table-column label="回复内容" min-width="220" show-overflow-tooltip>
              <template #default="{ row }">{{ row.content }}</template>
            </el-table-column>
            <el-table-column label="所属反馈" min-width="220" show-overflow-tooltip>
              <template #default="{ row }">
                <el-link type="primary" :underline="false" @click="goDetail(row.feedbackId)">
                  #{{ row.feedbackId }}
                </el-link>
                <span class="muted"> {{ row.feedbackContent || '（无正文）' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="评分" width="100">
              <template #default="{ row }">
                <StarRating :model-value="row.rating" readonly :size="12" />
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">{{ row.statusLabel || row.status || '-' }}</template>
            </el-table-column>
            <el-table-column prop="userName" label="反馈人" width="130">
              <template #default="{ row }">{{ row.userName || '-' }}</template>
            </el-table-column>
            <el-table-column label="回复时间" width="170">
              <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <el-pagination background layout="total, prev, pager, next"
                           :total="flowTotal" v-model:current-page="flowPage" :page-size="flowSize"
                           @current-change="loadFlow" />
          </div>
        </el-tab-pane>

        <!-- Tab2 用户会话 -->
        <el-tab-pane label="用户会话" name="conversation">
          <div class="conv-layout">
            <div class="conv-users" v-loading="userLoading">
              <div class="conv-users-head">用户列表（{{ userTotal }}）</div>
              <div v-if="userList.length === 0" class="conv-empty">无反馈用户</div>
              <button v-for="u in userList" :key="u.userId" type="button" class="conv-user-item"
                      :class="{ active: u.userId === selectedUserId }" @click="selectUser(u.userId)">
                <div class="conv-user-top">
                  <strong>{{ u.userName || u.userId || '未命名用户' }}</strong>
                  <span class="conv-user-time">{{ formatTime(u.lastTime) }}</span>
                </div>
                <div class="conv-user-sub">
                  <span>反馈 {{ u.feedbackCount }}</span>
                  <span>回复 {{ u.replyCount }}</span>
                  <span v-if="u.department" class="muted">{{ u.department }}</span>
                </div>
              </button>
              <div class="conv-users-pager">
                <el-pagination small layout="prev, pager, next" :total="userTotal"
                               v-model:current-page="userPage" :page-size="userSize"
                               @current-change="loadUsers" />
              </div>
            </div>

            <div class="conv-chat" v-loading="timelineLoading">
              <div v-if="!selectedUserId" class="conv-empty conv-empty-chat">请从左侧选择一个用户</div>
              <template v-else>
                <div class="conv-chat-head">
                  <strong>{{ userList.find((u) => u.userId === selectedUserId)?.userName || selectedUserId }}</strong>
                  <span class="muted">会话时间线（{{ timeline.length }} 条）</span>
                </div>
                <div class="conv-messages">
                  <div v-for="msg in timeline" :key="msg.kind + '-' + msg.id" class="conv-row"
                       :class="[msgClass(msg), { picked: msg.feedbackId === selectedFeedbackId }]"
                       @click="pickMessage(msg)">
                    <div class="conv-bubble">
                      <div class="conv-meta">
                        <strong>{{ senderLabelFor(msg) }}</strong>
                        <span>{{ formatTime(msg.createTime) }}</span>
                        <el-tag v-if="msg.senderType === 'SYSTEM'" size="small" type="info" effect="plain">
                          状态轨迹
                        </el-tag>
                        <el-tag v-else-if="msg.kind === 'FEEDBACK'" size="small" type="warning" effect="plain">
                          反馈 #{{ msg.feedbackId }}
                        </el-tag>
                        <el-tag v-else size="small" effect="plain">回复 #{{ msg.feedbackId }}</el-tag>
                        <el-tag v-if="msg.feedbackTypeLabel" size="small" effect="plain">{{ msg.feedbackTypeLabel }}</el-tag>
                        <el-tag v-if="msg.severityLabel" size="small" effect="plain">{{ msg.severityLabel }}</el-tag>
                      </div>
                      <div v-if="msg.modulePath" class="conv-module">{{ msg.modulePath }}</div>
                      <div class="conv-content">{{ msg.content }}</div>
                    </div>
                  </div>
                </div>
                <div class="conv-reply">
                  <div class="conv-reply-target">
                    回复目标：
                    <el-tag v-if="selectedFeedbackId != null" type="primary" size="small">
                      反馈 #{{ selectedFeedbackId }}
                    </el-tag>
                    <span v-else class="muted">请点选上方一条消息</span>
                  </div>
                  <el-input v-model="replyContent" type="textarea" :rows="2" maxlength="500" show-word-limit
                            placeholder="输入回复内容，用户将在客户端看到" :disabled="sending"
                            @keyup.ctrl.enter="onReplyInConversation" />
                  <div class="conv-reply-actions">
                    <small>Ctrl + Enter 快捷发送</small>
                    <el-button type="primary" size="small" :loading="sending"
                               :disabled="!replyContent.trim() || selectedFeedbackId == null"
                               @click="onReplyInConversation">发送回复</el-button>
                  </div>
                </div>
              </template>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.page-card { margin-bottom: 16px; }
.card-header { display: flex; align-items: center; justify-content: space-between; }
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.filter-bar.advanced { margin-top: 10px; padding-top: 10px; border-top: 1px dashed #ebeef5; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }
.muted { color: #909399; font-size: 12px; }

/* 用户会话：左右两栏 */
.conv-layout { display: flex; min-height: 560px; border: 1px solid #ebeef5; border-radius: 6px; overflow: hidden; }
.conv-users { width: 280px; flex: 0 0 280px; border-right: 1px solid #ebeef5; background: #fafafa; display: flex; flex-direction: column; }
.conv-users-head { padding: 12px; font-weight: 600; font-size: 14px; border-bottom: 1px solid #ebeef5; }
.conv-user-item { display: block; width: 100%; text-align: left; padding: 10px 12px; border: none; border-bottom: 1px solid #f0f0f0; background: transparent; cursor: pointer; font: inherit; }
.conv-user-item:hover { background: #f0f7ff; }
.conv-user-item.active { background: #e6f0ff; box-shadow: inset 3px 0 0 #409eff; }
.conv-user-top { display: flex; align-items: center; justify-content: space-between; gap: 6px; }
.conv-user-top strong { font-size: 13px; color: #303133; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.conv-user-time { color: #909399; font-size: 11px; flex: 0 0 auto; }
.conv-user-sub { display: flex; gap: 10px; margin-top: 4px; color: #606266; font-size: 12px; }
.conv-users-pager { margin-top: auto; padding: 8px; display: flex; justify-content: center; }
.conv-chat { flex: 1; display: flex; flex-direction: column; min-width: 0; }
.conv-chat-head { padding: 12px 16px; border-bottom: 1px solid #ebeef5; display: flex; align-items: center; gap: 10px; }
.conv-messages { flex: 1; overflow-y: auto; padding: 16px; display: flex; flex-direction: column; gap: 12px; background: #fff; }
.conv-row { display: flex; max-width: 78%; cursor: pointer; }
.conv-row.conv-user { align-self: flex-start; }
.conv-row.conv-admin { align-self: flex-end; }
.conv-row.conv-system { align-self: center; max-width: 92%; }
.conv-row.picked .conv-bubble { outline: 2px solid #409eff; outline-offset: 1px; }
.conv-bubble { padding: 10px 12px; border-radius: 8px; background: #f4f6fb; min-width: 0; }
.conv-admin .conv-bubble { background: #ecf9ec; }
.conv-system .conv-bubble { background: #f7f8fa; border: 1px dashed #dcdfe6; }
.conv-meta { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; font-size: 12px; color: #909399; }
.conv-meta strong { color: #303133; }
.conv-content { white-space: pre-wrap; word-break: break-all; font-size: 13px; line-height: 1.7; color: #303133; }
.conv-reply { border-top: 1px solid #ebeef5; padding: 12px 16px; background: #fafafa; }
.conv-reply-target { margin-bottom: 8px; font-size: 12px; color: #606266; }
.conv-reply-actions { display: flex; align-items: center; justify-content: space-between; margin-top: 8px; }
.conv-reply-actions small { color: #909399; }
.conv-empty { padding: 24px 12px; text-align: center; color: #909399; font-size: 13px; }
.conv-empty-chat { margin: auto; }
</style>
