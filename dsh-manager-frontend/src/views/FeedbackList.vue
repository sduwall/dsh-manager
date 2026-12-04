<script setup lang="ts">
/**
 * 用户反馈列表页。
 *
 * - 顶部统计概览：总量 / 平均分 / 待处理 / 处理中 / 已处理 / 低分，统计范围与当前筛选一致
 * - 多维筛选：评分、处理状态、来源、问题类型、关键词（内容/联系方式/用户名）、提交时间范围
 * - 处理状态流转：行内下拉直接调整状态（仅 feedback:manage 权限）
 * - 行点击进入详情页；顶部「提交反馈」入口仅 feedback:manage 权限可见
 * - 普通用户只能看到自己提交的反馈（服务端按 OIDC sub 隔离），且隐藏提交/流转与其他用户字段
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ChatDotRound } from '@element-plus/icons-vue'
import { getFeedbackSummary, listFeedbacks, updateFeedbackStatus } from '@/api/feedback'
import type { FeedbackItem, FeedbackStatus, FeedbackSummary } from '@/types/api'
import StarRating from '@/components/StarRating.vue'
import TimerangePicker from '@/components/TimerangePicker.vue'
import FeedbackDialog from '@/components/feedback/FeedbackDialog.vue'
import { formatTime } from '@/utils/time'
import { usePagination } from '@/composables/usePagination'
import { APP_VERSION } from '@/utils/appInfo'
import { useAuthStore } from '@/stores/auth'

/** 反馈管理权限：查看全部、管控端提交、状态流转均以此为准（与后端 feedback:manage 对齐） */
const authStore = useAuthStore()
const canManage = computed(() => authStore.can('feedback:manage'))

/** 处理状态选项（与后端 FeedbackStatus 枚举一致） */
const STATUS_OPTIONS: { value: FeedbackStatus; label: string; type: 'danger' | 'warning' | 'success' }[] = [
  { value: 'PENDING', label: '待处理', type: 'danger' },
  { value: 'PROCESSING', label: '处理中', type: 'warning' },
  { value: 'DONE', label: '已处理', type: 'success' },
]

/** 评分选项（5 档，文案与 StarRating 一致） */
const RATING_OPTIONS = [
  { value: 5, label: '5 星 超级赞' },
  { value: 4, label: '4 星 满意' },
  { value: 3, label: '3 星 一般般' },
  { value: 2, label: '2 星 不满意' },
  { value: 1, label: '1 星 很糟糕' },
]

/** 问题类型选项（与后端 FeedbackIssueType 枚举一致） */
const ISSUE_OPTIONS = [
  { value: 'CRASH', label: '崩溃闪退' },
  { value: 'PERF_SLOW', label: '卡顿性能' },
  { value: 'FUNCTION_ERROR', label: '功能异常' },
  { value: 'DATA_ERROR', label: '数据错误' },
  { value: 'UI_UX', label: '界面体验' },
  { value: 'OTHER', label: '其他' },
]

const SOURCE_OPTIONS = [
  { value: 'WEB', label: '管控台' },
  { value: 'CLIENT', label: '客户端' },
]

const FEEDBACK_TYPE_OPTIONS = [
  { value: 'ISSUE', label: '问题反馈' },
  { value: 'SUGGESTION', label: '功能建议' },
  { value: 'EXPERIENCE', label: '体验优化' },
  { value: 'OTHER', label: '其他' },
]

const SEVERITY_OPTIONS = [
  { value: 'MINOR', label: '轻微' },
  { value: 'NORMAL', label: '一般' },
  { value: 'MAJOR', label: '严重' },
  { value: 'BLOCKER', label: '阻塞' },
]

const router = useRouter()
const loading = ref(false)
const list = ref<FeedbackItem[]>([])
const summary = ref<FeedbackSummary | null>(null)
const feedbackVisible = ref(false)

const range = ref<[string, string] | null>(null)
const updateRange = ref<[string, string] | null>(null)
const replyRange = ref<[string, string] | null>(null)
const advancedOpen = ref(false)

const filters = reactive({
  rating: undefined as number | undefined,
  minRating: undefined as number | undefined,
  maxRating: undefined as number | undefined,
  status: undefined as string | undefined,
  source: undefined as string | undefined,
  issueType: undefined as string | undefined,
  feedbackType: undefined as string | undefined,
  severity: undefined as string | undefined,
  modulePath: '',
  keyword: '',
  // 提交人
  userId: '',
  userName: '',
  department: '',
  tenantId: '',
  // 客户端
  clientVersion: '',
  ip: '',
  // 回复
  hasReply: undefined as boolean | undefined,
  replyUserId: '',
  replyKeyword: '',
  // 排序
  orderBy: 'createTime' as 'createTime' | 'updateTime' | 'rating',
  orderDirection: 'desc' as 'asc' | 'desc',
})

/** 组装查询条件（列表与统计共用，保证概览随筛选变化） */
function buildParams(p?: number, s?: number) {
  return {
    page: p,
    size: s,
    rating: filters.rating,
    minRating: filters.minRating,
    maxRating: filters.maxRating,
    status: filters.status,
    source: filters.source,
    issueType: filters.issueType,
    feedbackType: filters.feedbackType,
    severity: filters.severity,
    modulePath: filters.modulePath.trim() || undefined,
    keyword: filters.keyword.trim() || undefined,
    userId: filters.userId.trim() || undefined,
    userName: filters.userName.trim() || undefined,
    department: filters.department.trim() || undefined,
    tenantId: filters.tenantId.trim() || undefined,
    clientVersion: filters.clientVersion.trim() || undefined,
    ip: filters.ip.trim() || undefined,
    hasReply: filters.hasReply,
    replyUserId: filters.replyUserId.trim() || undefined,
    replyKeyword: filters.replyKeyword.trim() || undefined,
    startTime: range.value?.[0],
    endTime: range.value?.[1],
    updateStartTime: updateRange.value?.[0],
    updateEndTime: updateRange.value?.[1],
    replyStartTime: replyRange.value?.[0],
    replyEndTime: replyRange.value?.[1],
    orderBy: filters.orderBy,
    orderDirection: filters.orderDirection,
  }
}

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const [res, sum] = await Promise.all([
      listFeedbacks(buildParams(p, s)),
      getFeedbackSummary(buildParams()),
    ])
    list.value = res.list
    total.value = res.total
    summary.value = sum
  } finally {
    loading.value = false
  }
})

onMounted(() => {
  void load()
})

function onSearch(): void {
  page.value = 1
  void load()
}

function onReset(): void {
  filters.rating = undefined
  filters.minRating = undefined
  filters.maxRating = undefined
  filters.status = undefined
  filters.source = undefined
  filters.issueType = undefined
  filters.feedbackType = undefined
  filters.severity = undefined
  filters.modulePath = ''
  filters.keyword = ''
  filters.userId = ''
  filters.userName = ''
  filters.department = ''
  filters.tenantId = ''
  filters.clientVersion = ''
  filters.ip = ''
  filters.hasReply = undefined
  filters.replyUserId = ''
  filters.replyKeyword = ''
  filters.orderBy = 'createTime'
  filters.orderDirection = 'desc'
  range.value = null
  updateRange.value = null
  replyRange.value = null
  onSearch()
}

function statusType(status?: string): 'danger' | 'warning' | 'success' | 'info' {
  return STATUS_OPTIONS.find((item) => item.value === status)?.type ?? 'info'
}

function goDetail(row: FeedbackItem): void {
  void router.push({ name: 'feedback-detail', params: { id: row.id } })
}

/** 行内状态流转：成功后局部替换该行，避免整页刷新丢失滚动位置 */
async function onStatusChange(row: FeedbackItem, status: FeedbackStatus): Promise<void> {
  const updated = await updateFeedbackStatus(row.id, status)
  const index = list.value.findIndex((item) => item.id === row.id)
  if (index >= 0) list.value[index] = updated
  ElMessage.success('状态已更新')
  summary.value = await getFeedbackSummary(buildParams())
}

function onSubmitted(): void {
  void load()
}
</script>

<template>
  <div>
    <!-- 统计概览：范围与当前筛选一致 -->
    <el-card class="page-card" v-loading="loading">
      <div class="summary-bar">
        <div class="summary-item">
          <span class="summary-label">反馈总量</span>
          <span class="summary-value">{{ summary?.total ?? 0 }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">平均评分</span>
          <span class="summary-value is-rating">{{ summary?.avgRating ?? 0 }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">待处理</span>
          <span class="summary-value is-pending">{{ summary?.pendingCount ?? 0 }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">处理中</span>
          <span class="summary-value is-processing">{{ summary?.processingCount ?? 0 }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">已处理</span>
          <span class="summary-value is-done">{{ summary?.doneCount ?? 0 }}</span>
        </div>
        <div class="summary-item">
          <span class="summary-label">低分反馈（≤2 星）</span>
          <span class="summary-value is-low">{{ summary?.lowRatingCount ?? 0 }}</span>
        </div>
        <div class="summary-actions">
          <el-button v-if="canManage" type="primary" :icon="ChatDotRound" @click="feedbackVisible = true">
            提交反馈
          </el-button>
        </div>
      </div>
    </el-card>

    <!-- 多维筛选：常用条件常驻，其余收进「更多筛选」 -->
    <el-card class="page-card">
      <div class="filter-bar">
        <TimerangePicker v-model="range" @change="onSearch" />
        <el-select v-model="filters.rating" placeholder="评分" clearable style="width: 140px" @change="onSearch">
          <el-option v-for="item in RATING_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.status" placeholder="处理状态" clearable style="width: 120px" @change="onSearch">
          <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.source" placeholder="来源" clearable style="width: 110px" @change="onSearch">
          <el-option v-for="item in SOURCE_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="filters.feedbackType" placeholder="反馈类型" clearable style="width: 120px" @change="onSearch">
          <el-option v-for="item in FEEDBACK_TYPE_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input v-model="filters.keyword" placeholder="内容 / 联系方式 / 用户名 / 回复" clearable style="width: 220px"
                  @keyup.enter="onSearch" />
        <el-button type="primary" :loading="loading" @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
        <el-button link type="primary" @click="advancedOpen = !advancedOpen">
          {{ advancedOpen ? '收起筛选' : '更多筛选' }}
        </el-button>
      </div>

      <div v-if="advancedOpen" class="advanced-filters">
        <div class="advanced-group">
          <div class="advanced-group-title">提交人</div>
          <el-input v-model="filters.userId" placeholder="用户 ID（精确）" clearable style="width: 180px" @keyup.enter="onSearch" />
          <el-input v-model="filters.userName" placeholder="用户名（模糊）" clearable style="width: 180px" @keyup.enter="onSearch" />
          <el-input v-model="filters.department" placeholder="部门（模糊）" clearable style="width: 150px" @keyup.enter="onSearch" />
          <el-input v-model="filters.tenantId" placeholder="租户 ID" clearable style="width: 150px" @keyup.enter="onSearch" />
        </div>
        <div class="advanced-group">
          <div class="advanced-group-title">客户端与评分</div>
          <el-input v-model="filters.clientVersion" placeholder="客户端版本（精确）" clearable style="width: 170px" @keyup.enter="onSearch" />
          <el-input v-model="filters.ip" placeholder="来源 IP（模糊）" clearable style="width: 160px" @keyup.enter="onSearch" />
          <el-input-number v-model="filters.minRating" :min="1" :max="5" controls-position="right" placeholder="最低分" style="width: 110px" />
          <el-input-number v-model="filters.maxRating" :min="1" :max="5" controls-position="right" placeholder="最高分" style="width: 110px" />
          <el-select v-model="filters.issueType" placeholder="问题类型" clearable style="width: 130px" @change="onSearch">
            <el-option v-for="item in ISSUE_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <el-select v-model="filters.severity" placeholder="严重程度" clearable style="width: 120px" @change="onSearch">
            <el-option v-for="item in SEVERITY_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <el-input v-model="filters.modulePath" placeholder="模块 / 页面（模糊）" clearable style="width: 160px" @keyup.enter="onSearch" />
        </div>
        <div class="advanced-group">
          <div class="advanced-group-title">回复情况</div>
          <el-select v-model="filters.hasReply" placeholder="有无回复" clearable style="width: 120px" @change="onSearch">
            <el-option label="有回复" :value="true" />
            <el-option label="无回复" :value="false" />
          </el-select>
          <el-input v-model="filters.replyUserId" placeholder="回复人 ID" clearable style="width: 160px" @keyup.enter="onSearch" />
          <el-input v-model="filters.replyKeyword" placeholder="回复内容关键词" clearable style="width: 180px" @keyup.enter="onSearch" />
          <span class="advanced-label">回复时间</span>
          <TimerangePicker v-model="replyRange" @change="onSearch" />
        </div>
        <div class="advanced-group">
          <div class="advanced-group-title">时间范围与排序</div>
          <span class="advanced-label">更新时间</span>
          <TimerangePicker v-model="updateRange" @change="onSearch" />
          <el-select v-model="filters.orderBy" style="width: 130px" @change="onSearch">
            <el-option label="提交时间" value="createTime" />
            <el-option label="更新时间" value="updateTime" />
            <el-option label="评分" value="rating" />
          </el-select>
          <el-select v-model="filters.orderDirection" style="width: 100px" @change="onSearch">
            <el-option label="倒序" value="desc" />
            <el-option label="正序" value="asc" />
          </el-select>
        </div>
      </div>
    </el-card>

    <el-card class="page-card">
      <template #header>用户反馈（{{ total }}）</template>
      <el-table v-loading="loading" :data="list" border stripe @row-click="goDetail">
        <el-table-column label="评分" width="140">
          <template #default="{ row }">
            <StarRating :model-value="row.rating" readonly :size="14" />
          </template>
        </el-table-column>
        <el-table-column prop="content" label="意见内容" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ row.content || '-' }}</template>
        </el-table-column>
        <el-table-column prop="issueTypeLabels" label="问题类型" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.issueTypeLabels || '-' }}</template>
        </el-table-column>
        <el-table-column label="反馈类型" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.feedbackTypeLabel" size="small" effect="plain">{{ row.feedbackTypeLabel }}</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="严重程度" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.severityLabel" size="small"
              :type="row.severity === 'BLOCKER' ? 'danger' : row.severity === 'MAJOR' ? 'warning' : 'info'"
              effect="plain">{{ row.severityLabel }}</el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="modulePath" label="模块/页面" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.modulePath || '-' }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" prop="userName" label="用户" min-width="110">
          <template #default="{ row }">{{ row.userName || '-' }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" prop="department" label="部门" min-width="120">
          <template #default="{ row }">{{ row.department || '-' }}</template>
        </el-table-column>
        <el-table-column prop="contact" label="联系方式" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.contact || '-' }}</template>
        </el-table-column>
        <el-table-column prop="clientVersion" label="版本" width="100">
          <template #default="{ row }">{{ row.clientVersion || '-' }}</template>
        </el-table-column>
        <el-table-column label="沟通" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.replyCount > 0" size="small" type="warning" effect="plain">
              {{ row.replyCount }} 条
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="来源" width="90">
          <template #default="{ row }">{{ row.source === 'CLIENT' ? '客户端' : '管控台' }}</template>
        </el-table-column>
        <el-table-column label="提交时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="处理状态" width="130" fixed="right">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small" effect="light">
              {{ row.statusLabel || row.status || '-' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <!--
              操作区用统一 flex 容器：el-dropdown 自身是 inline-flex 的 div，
              会打断 Element Plus 的 `.el-button + .el-button { margin-left: 12px }`
              相邻选择器 —— 按钮会贴在一起，且两者 vertical-align 基准不同（inline-flex vs middle）
              导致基线错位。放进 flex 容器后由 gap 控距、align-items 统一对齐。
            -->
            <div class="feedback-row-actions">
              <el-dropdown v-if="canManage" trigger="click" @command="(cmd: FeedbackStatus) => onStatusChange(row, cmd)">
                <el-button link type="primary" @click.stop>流转状态</el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-for="item in STATUS_OPTIONS" :key="item.value" :command="item.value"
                                      :disabled="row.status === item.value">
                      {{ item.label }}
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button link type="primary" @click.stop="goDetail(row)">详情</el-button>
            </div>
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

    <FeedbackDialog v-model="feedbackVisible" :app-version="APP_VERSION" @submitted="onSubmitted" />
  </div>
</template>

<style scoped>
/*
 * 操作列：两个操作统一放进 flex 容器。
 * el-dropdown 打断了 `.el-button + .el-button` 的 12px 间距规则，
 * 且它与 el-button 的 vertical-align 基准不同（inline-flex vs middle），
 * 直接并列会让「流转状态」与「详情」贴在一起且基线错位。
 */
.feedback-row-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}
.summary-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 28px;
}
.summary-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.summary-label {
  color: #909399;
  font-size: 12px;
}
.summary-value {
  color: #1f2a44;
  font-size: 20px;
  font-weight: 700;
  line-height: 1.2;
}
.summary-value.is-rating { color: #ffb400; }
.summary-value.is-pending { color: #f56c6c; }
.summary-value.is-processing { color: #e6a23c; }
.summary-value.is-done { color: #67c23a; }
.summary-value.is-low { color: #f56c6c; }
.summary-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}
.advanced-filters {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #e4e7ed;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.advanced-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.advanced-group-title {
  width: 90px;
  flex: 0 0 90px;
  color: #606266;
  font-size: 12px;
  font-weight: 600;
}
.advanced-label {
  color: #909399;
  font-size: 12px;
}
</style>
