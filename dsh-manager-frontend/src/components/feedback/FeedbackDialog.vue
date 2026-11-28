<script setup lang="ts">
/**
 * 意见反馈弹窗（设置 - 意见反馈）。
 *
 * 交互遵循业界通用流程：评分 → 补充描述 → 提交。
 * - 5 档五角星评分（StarRating），低分（≤2 星）展开问题类型归类
 * - 建议文本框 placeholder 为「错过您的建议，我们可能失去优化机会！」，上限 500 字
 * - 默认附带环境信息（UA/分辨率/页面地址），降低问题定位成本
 * - fingerprint 在一次弹窗生命周期内固定，重复点击/网络重试不会产生重复记录
 * - 提交时携带当前登录用户名（userName），便于在反馈列表区分提交人；
 *   管控台为共享 Token 鉴权、无用户档案，故 department / tenantId 无来源，不上报
 */
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { submitFeedback } from '@/api/feedback'
import type { FeedbackIssueType } from '@/types/api'
import StarRating from '@/components/StarRating.vue'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{
  modelValue: boolean
  /** 当前管控台版本（随反馈一起上报，便于定位） */
  appVersion?: string
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'submitted', id: number): void
}>()

const authStore = useAuthStore()

/**
 * 管控台为共享 Token 单管理员模型，WEB 反馈的提交人即 console 操作员。
 * 登录时已记录用户名时优先用之；对「改动前已登录、未重新登录」的旧会话，
 * 以 CONSOLE_OPERATOR 兜底，避免必须重新登录才能署名（单管理员下等同）。
 */
const CONSOLE_OPERATOR = 'admin'

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

/** 问题类型选项（低分场景归类） */
const ISSUE_OPTIONS: { value: FeedbackIssueType; label: string }[] = [
  { value: 'CRASH', label: '崩溃闪退' },
  { value: 'PERF_SLOW', label: '卡顿性能' },
  { value: 'FUNCTION_ERROR', label: '功能异常' },
  { value: 'DATA_ERROR', label: '数据错误' },
  { value: 'UI_UX', label: '界面体验' },
  { value: 'OTHER', label: '其他' },
]

const CONTENT_PLACEHOLDER = '错过您的建议，我们可能失去优化机会！'

/** 反馈类型 / 严重程度选项（与后端枚举一致） */
const FEEDBACK_TYPES = [
  { value: 'ISSUE', label: '问题反馈' },
  { value: 'SUGGESTION', label: '功能建议' },
  { value: 'EXPERIENCE', label: '体验优化' },
  { value: 'OTHER', label: '其他' },
]
const SEVERITIES = [
  { value: 'MINOR', label: '轻微' },
  { value: 'NORMAL', label: '一般' },
  { value: 'MAJOR', label: '严重' },
  { value: 'BLOCKER', label: '阻塞' },
]

const rating = ref(0)
const content = ref('')
const contact = ref('')
const feedbackType = ref('ISSUE')
const severity = ref('')
const modulePath = ref('')
const issueTypes = ref<FeedbackIssueType[]>([])
const withEnvInfo = ref(true)
const submitting = ref(false)
const fingerprint = ref('')

/** 低分（≤2 星）引导用户归类问题 */
const lowScore = computed(() => rating.value > 0 && rating.value <= 2)

watch(
  () => props.modelValue,
  (open) => {
    if (open) reset()
  },
)

function reset(): void {
  rating.value = 0
  content.value = ''
  contact.value = ''
  feedbackType.value = 'ISSUE'
  severity.value = ''
  modulePath.value = ''
  issueTypes.value = []
  withEnvInfo.value = true
  fingerprint.value = generateFingerprint()
}

function generateFingerprint(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `fb-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

/** 采集环境信息（UA / 分辨率 / 页面地址） */
function collectEnvInfo(): string {
  try {
    return JSON.stringify({
      ua: navigator.userAgent,
      screen: `${window.screen.width}x${window.screen.height}`,
      url: window.location.href,
      lang: navigator.language,
      ts: new Date().toISOString(),
    })
  } catch {
    return ''
  }
}

async function onSubmit(): Promise<void> {
  if (rating.value === 0) {
    ElMessage.warning('请先为本次体验打分')
    return
  }

  submitting.value = true
  try {
    const result = await submitFeedback({
      rating: rating.value,
      content: content.value.trim() || undefined,
      issueTypes: issueTypes.value.length > 0 ? issueTypes.value : undefined,
      feedbackType: feedbackType.value,
      severity: severity.value || undefined,
      modulePath: modulePath.value.trim() || undefined,
      contact: contact.value.trim() || undefined,
      clientVersion: props.appVersion,
      source: 'WEB',
      envInfo: withEnvInfo.value ? collectEnvInfo() : undefined,
      fingerprint: fingerprint.value || undefined,
      // 署名：优先用登录时记录的用户名；旧会话未记录时兜底为 console 操作员，无需重新登录
      userName: authStore.username || CONSOLE_OPERATOR,
    })
    ElMessage.success(result.duplicated ? '该反馈已提交，感谢支持' : '感谢反馈，我们会认真对待每一条建议')
    emit('submitted', result.id)
    visible.value = false
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="意见反馈" width="560px" :close-on-click-modal="false"
             append-to-body class="feedback-dialog">
    <div class="feedback-body">
      <p class="feedback-tip">您的每一条反馈，都会被认真对待。</p>

      <div class="feedback-field">
        <div class="feedback-label">整体体验评分<span class="required">*</span></div>
        <StarRating v-model="rating" />
      </div>

      <div v-if="lowScore" class="feedback-field issue-field">
        <div class="feedback-label">哪方面让您不满意？<span class="optional">（选填）</span></div>
        <el-checkbox-group v-model="issueTypes">
          <el-checkbox v-for="option in ISSUE_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </el-checkbox>
        </el-checkbox-group>
      </div>

      <div class="feedback-field">
        <div class="feedback-label">反馈类型<span class="required">*</span></div>
        <el-radio-group v-model="feedbackType">
          <el-radio v-for="option in FEEDBACK_TYPES" :key="option.value" :value="option.value">
            {{ option.label }}
          </el-radio>
        </el-radio-group>
      </div>

      <div class="feedback-field">
        <div class="feedback-label">严重程度<span class="optional">（选填）</span></div>
        <el-radio-group v-model="severity">
          <el-radio v-for="option in SEVERITIES" :key="option.value" :value="option.value">
            {{ option.label }}
          </el-radio>
        </el-radio-group>
      </div>

      <div class="feedback-field">
        <div class="feedback-label">模块 / 页面定位<span class="optional">（选填）</span></div>
        <el-input v-model="modulePath" placeholder="例如：工作台 / 会话页" maxlength="128" clearable />
      </div>

      <div class="feedback-field">
        <div class="feedback-label">意见建议<span class="optional">（选填）</span></div>
        <el-input v-model="content" type="textarea" :rows="5" maxlength="500" show-word-limit
                  :placeholder="CONTENT_PLACEHOLDER" />
      </div>

      <div class="feedback-field">
        <div class="feedback-label">联系方式<span class="optional">（选填，便于回访）</span></div>
        <el-input v-model="contact" placeholder="邮箱 / 手机号 / 工号" maxlength="64" clearable />
      </div>

      <el-checkbox v-model="withEnvInfo" class="env-check">
        同时提交当前版本与环境信息（浏览器、分辨率、页面地址），便于定位问题
      </el-checkbox>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" :disabled="rating === 0" @click="onSubmit">
        提交反馈
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.feedback-body {
  padding-top: 4px;
}
.feedback-tip {
  margin: 0 0 16px;
  color: #606266;
  font-size: 13px;
}
.feedback-field {
  margin-bottom: 18px;
}
.feedback-label {
  margin-bottom: 8px;
  color: #303133;
  font-size: 13px;
  font-weight: 600;
}
.required {
  margin-left: 4px;
  color: #f56c6c;
}
.optional {
  margin-left: 4px;
  color: #909399;
  font-weight: 400;
}
.issue-field {
  padding: 12px;
  border-radius: 8px;
  background: #fbfbff;
  border: 1px dashed #d6dcf5;
}
.env-check {
  color: #606266;
  font-size: 12px;
}
</style>
