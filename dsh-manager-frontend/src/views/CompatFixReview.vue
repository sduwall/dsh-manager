<script setup lang="ts">
/**
 * 版本修正审核页。
 *
 * 客户端在 install 时发现「管控端配的版本不对」（dsh 报 incompatible with dsh x.y.z），
 * 会把冲突细节上报到这里。客户端只能提建议，**必须本页批准才真正改配方/工作台的配置**——
 * 否则任意一台终端的运行时版本都能回写公共目录。
 *
 * 状态：待审核 → 已生效｜已驳回｜已撤单｜过期作废；批准后若生效失败停在「生效失败」，可重试。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getCompatFix,
  listCompatFixes,
  retryCompatFix,
  reviewCompatFix,
  type CompatFixItem,
} from '@/api/compatFix'
import { useCompatReviewBadgeStore } from '@/stores/compatReviewBadge'

/** 侧栏角标：审核/驳回/重试成功后立刻重算，不必等 60s 轮询。 */
const compatBadge = useCompatReviewBadgeStore()

const loading = ref(false)
const rows = ref<CompatFixItem[]>([])
const status = ref('PENDING')
const keyword = ref('')

const detailVisible = ref(false)
const detail = ref<CompatFixItem | null>(null)
const reviewComment = ref('')
const amendedRange = ref('')

const statusOptions = [
  { label: '待审核', value: 'PENDING' },
  { label: '已生效', value: 'APPLIED' },
  { label: '生效失败', value: 'APPLY_FAILED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已撤单', value: 'WITHDRAWN' },
  { label: '过期作废', value: 'EXPIRED' },
  { label: '全部', value: 'ALL' },
]

/** 状态 → el-tag 颜色，颜色语义与流程一致（灰=未完成，绿=已生效，红=被拒/失败）。 */
function tagType(s: string) {
  if (s === 'APPLIED') return 'success'
  if (s === 'REJECTED' || s === 'APPLY_FAILED') return 'danger'
  if (s === 'PENDING') return 'warning'
  return 'info'
}

async function load() {
  loading.value = true
  try {
    rows.value = await listCompatFixes({
      status: status.value,
      keyword: keyword.value.trim() || undefined,
    })
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function openDetail(row: CompatFixItem) {
  try {
    detail.value = await getCompatFix(row.id)
    amendedRange.value = detail.value.proposal?.targetRange ?? ''
    reviewComment.value = ''
    detailVisible.value = true
  } catch {
    /* 拦截器已提示 */
  }
}

async function approve() {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm(
      '批准会立即改写该配方/工作台的安装规格与适用区间，确认继续？',
      '批准并生效',
      { type: 'warning', confirmButtonText: '批准', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    const payload = {
      action: 'APPROVE' as const,
      comment: reviewComment.value.trim() || undefined,
      proposal: amendedRange.value.trim()
        ? { ...detail.value.proposal, targetRange: amendedRange.value.trim() }
        : undefined,
    }
    const result = await reviewCompatFix(detail.value.id, payload)
    detail.value = result
    void compatBadge.refresh()
    if (result.status === 'APPLY_FAILED') {
      // 审批成功但数据变更失败：停在弹窗，让管理员看到原因并直接重试。
      ElMessage.warning('已批准，但生效失败：' + (result.appliedSummary || '请重试'))
      await load()
      return
    }
    ElMessage.success('已批准并生效：' + (result.appliedSummary || '完成'))
    detailVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示（含「批准成功但生效失败」） */
  }
}

async function reject() {
  if (!detail.value) return
  try {
    detail.value = await reviewCompatFix(detail.value.id, {
      action: 'REJECT',
      comment: reviewComment.value.trim() || undefined,
    })
    void compatBadge.refresh()
    ElMessage.success('已驳回，未改动任何配置')
    detailVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function retry() {
  if (!detail.value) return
  try {
    const result = await retryCompatFix(detail.value.id)
    detail.value = result
    if (result.status === 'APPLY_FAILED') {
      ElMessage.warning('重试仍未成功：' + (result.appliedSummary || '请检查目标数据'))
    } else {
      ElMessage.success('重试成功：' + (result.appliedSummary || '完成'))
    }
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

const canReview = computed(() => detail.value?.status === 'PENDING')
const canRetry = computed(() => detail.value?.status === 'APPLY_FAILED')

onMounted(load)
</script>

<template>
  <div class="page">
    <el-card shadow="never">
      <div class="toolbar">
        <el-select v-model="status" style="width: 150px" @change="load">
          <el-option v-for="o in statusOptions" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-input
          v-model="keyword"
          style="width: 240px"
          placeholder="配方码 / 工作台码 / 客户端标识"
          clearable
          @keyup.enter="load"
        />
        <el-button @click="load">查询</el-button>
        <div class="hint">
          客户端只能上报，不会直接改配置；这里的「批准」才会真正生效。
        </div>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe>
        <el-table-column prop="targetCode" label="目标" min-width="150">
          <template #default="{ row }">
            <el-tag size="small">{{ row.targetType === 'RECIPE' ? '配方' : '工作台' }}</el-tag>
            {{ row.targetCode }}
          </template>
        </el-table-column>
        <el-table-column prop="runtimeVersion" label="客户端 dsh" width="140" />
        <el-table-column prop="clientId" label="客户端" width="150" />
        <el-table-column label="冲突条目" min-width="200">
          <template #default="{ row }">
            <span class="sub-text">{{ row.issues?.length || 0 }} 个</span>
            <span v-if="row.issues?.length" class="sub-text">
              · {{ row.issues[0].spec }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="上报次数" width="95">
          <template #default="{ row }">{{ row.reportCount }}</template>
        </el-table-column>
        <el-table-column label="影响设备" width="95">
          <template #default="{ row }">
            <el-tag v-if="(row.affectedClients || 0) > 1" type="danger" size="small">
              {{ row.affectedClients }} 台
            </el-tag>
            <span v-else class="sub-text">{{ row.affectedClients || 1 }} 台</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="tagType(row.status)" size="small">{{ row.statusLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="上报时间" width="170" />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看/审核</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="detailVisible" title="版本修正工单" width="720px">
      <div v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="目标">
            {{ detail.targetType === 'RECIPE' ? '配方' : '工作台' }} · {{ detail.targetCode }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="tagType(detail.status)" size="small">{{ detail.statusLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="客户端 dsh">{{ detail.runtimeVersion }}</el-descriptions-item>
          <el-descriptions-item label="客户端">{{ detail.clientId || '—' }}</el-descriptions-item>
          <el-descriptions-item label="profile">{{ detail.profileCode || '—' }}</el-descriptions-item>
          <el-descriptions-item label="上报次数">{{ detail.reportCount }}</el-descriptions-item>
          <el-descriptions-item label="超时时间">{{ detail.expireTime }}</el-descriptions-item>
          <el-descriptions-item label="审核人">{{ detail.reviewerName || '—' }}</el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">上报设备（{{ detail.reporters?.length || detail.affectedClients || 0 }} 台）</el-divider>
        <el-table :data="detail.reporters || []" size="small" border>
          <el-table-column prop="clientId" label="设备" width="150" />
          <el-table-column prop="clientUser" label="用户" width="120" />
          <el-table-column prop="profileCode" label="profile" width="140" />
          <el-table-column prop="reportCount" label="上报次数" width="90" />
          <el-table-column prop="lastReportTime" label="最近上报" width="160" />
          <el-table-column prop="lastError" label="最近报错" min-width="200" show-overflow-tooltip />
        </el-table>
        <div class="hint" style="margin-top: 4px">
          多台客户端撞到同一问题会自动合并为一张工单；批准一次即对所有设备生效。
        </div>

        <el-divider content-position="left">冲突明细</el-divider>
        <el-table :data="detail.issues" size="small" border>
          <el-table-column prop="spec" label="安装规格" min-width="200" />
          <el-table-column prop="requiredRange" label="该包要求" width="140" />
          <el-table-column prop="targetRange" label="目标声明" width="140" />
        </el-table>

        <el-divider content-position="left">建议改法</el-divider>
        <el-table :data="detail.proposal?.assetPatches || []" size="small" border>
          <el-table-column prop="fromSpec" label="原规格" min-width="200" />
          <el-table-column prop="toSpec" label="建议改为" min-width="200" />
        </el-table>
        <el-form label-width="120px" style="margin-top: 12px">
          <el-form-item label="适用区间">
            <el-input v-model="amendedRange" placeholder="如 >=0.2.2-rc.5 <0.3.0" :disabled="!canReview" />
            <div class="hint">批准前可改；留空表示不动该目标的区间。</div>
          </el-form-item>
          <el-form-item label="审核意见">
            <el-input v-model="reviewComment" type="textarea" :rows="2" :disabled="!canReview" />
          </el-form-item>
        </el-form>
        <el-alert
          v-if="detail.appliedSummary"
          type="success"
          :closable="false"
          :title="'已生效：' + detail.appliedSummary"
        />

        <el-divider content-position="left">处理轨迹</el-divider>
        <el-timeline>
          <el-timeline-item
            v-for="(e, i) in detail.events || []"
            :key="i"
            :timestamp="e.createTime"
          >
            {{ e.actorType === 'SYSTEM' ? '系统' : e.actorName || e.actorType }}
            {{ e.fromStatus ? `${e.fromStatus} → ` : '' }}{{ e.toStatus }} · {{ e.comment }}
          </el-timeline-item>
        </el-timeline>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button v-if="canRetry" type="warning" @click="retry">重试生效</el-button>
        <el-button v-if="canReview" @click="reject">驳回</el-button>
        <el-button v-if="canReview" type="primary" @click="approve">批准并生效</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page {
  padding: 4px;
}
.toolbar {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}
.sub-text {
  color: #909399;
  font-size: 12px;
}
</style>
