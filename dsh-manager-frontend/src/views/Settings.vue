<script setup lang="ts">
/**
 * 设置页：意见反馈 + 版本情况。
 *
 * - 意见反馈：弹窗提交（5 档五角星评分 + 建议描述），数据落库由后端统一收集
 * - 版本情况：版本时间线（最新/NEW 标记、三类更新内容），支持发布/编辑/下线/删除
 * - 新版本红点：进入本页即把最新版本标记为已读（状态存 localStorage，见 useReleaseUpdate）
 */
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ChatDotRound, Plus, Refresh } from '@element-plus/icons-vue'
import { deleteRelease, listReleases, offlineRelease, publishRelease } from '@/api/release'
import type { ReleaseNote } from '@/types/api'
import { usePagination } from '@/composables/usePagination'
import { useReleaseUpdate } from '@/composables/useReleaseUpdate'
import FeedbackDialog from '@/components/feedback/FeedbackDialog.vue'
import ReleaseEditDialog from '@/components/release/ReleaseEditDialog.vue'
import ReleaseTimeline from '@/components/release/ReleaseTimeline.vue'
import { APP_VERSION } from '@/utils/appInfo'

const loading = ref(false)
const list = ref<ReleaseNote[]>([])

const { hasUpdate, loadLatest, markRead } = useReleaseUpdate()

const { page, size, total, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    // 管理端视角：包含草稿与已下线版本
    const res = await listReleases({ page: p, size: s, includeDraft: true })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
})

const feedbackVisible = ref(false)
const editVisible = ref(false)
const editing = ref<ReleaseNote | null>(null)

/** 头部展示的最新版本：优先取服务端标记的最新版本 */
const latestSummary = computed<ReleaseNote | null>(
  () => list.value.find((item) => item.latest) ?? list.value[0] ?? null,
)

async function reloadAll(): Promise<void> {
  await Promise.all([load(), loadLatest()])
  markRead()
}

onMounted(() => {
  void reloadAll()
  window.addEventListener('workbuddy:refresh-page', onRefresh)
})

onUnmounted(() => {
  window.removeEventListener('workbuddy:refresh-page', onRefresh)
})

function onRefresh(): void {
  void reloadAll()
}

function openCreate(): void {
  editing.value = null
  editVisible.value = true
}

function onEdit(release: ReleaseNote): void {
  editing.value = release
  editVisible.value = true
}

function onSaved(): void {
  void reloadAll()
}

async function onPublish(release: ReleaseNote): Promise<void> {
  await publishRelease(release.id)
  ElMessage.success('发布成功')
  void reloadAll()
}

async function onOffline(release: ReleaseNote): Promise<void> {
  const confirmed = await ElMessageBox.confirm(
    `确认下线版本 v${release.version}？下线后客户端将不再看到该版本说明（可重新发布）。`,
    '下线确认',
    { type: 'warning', confirmButtonText: '确认下线', cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return

  await offlineRelease(release.id)
  ElMessage.success('已下线')
  void reloadAll()
}

async function onDelete(release: ReleaseNote): Promise<void> {
  const confirmed = await ElMessageBox.confirm(
    `确认删除版本 v${release.version}？删除后不可恢复。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return

  await deleteRelease(release.id)
  ElMessage.success('删除成功')
  // 删除末页最后一条时回退一页，避免停留在空页
  if (list.value.length === 1 && page.value > 1) {
    page.value -= 1
  }
  void reloadAll()
}
</script>

<template>
  <div>
    <!-- 模块一：意见反馈 -->
    <el-card class="page-card">
      <template #header>
        <div class="card-header">
          <span class="card-title">意见反馈</span>
          <el-button type="primary" :icon="ChatDotRound" @click="feedbackVisible = true">去反馈</el-button>
        </div>
      </template>
      <div class="feedback-intro">
        <div class="intro-text">
          <p class="intro-main">遇到问题或有好的想法？告诉我们吧</p>
          <p class="intro-sub">
            评分 + 一句话建议，1 分钟即可完成；低分场景可勾选问题类型，帮助我们更快定位。
            当前管控台版本 v{{ APP_VERSION }}，将随反馈一并提交。
          </p>
        </div>
      </div>
    </el-card>

    <!-- 模块二：版本情况 -->
    <el-card class="page-card" v-loading="loading">
      <template #header>
        <div class="card-header">
          <div class="header-left">
            <span class="card-title">版本情况</span>
            <template v-if="latestSummary">
              <span class="latest-version">最新版本 v{{ latestSummary.version }}</span>
              <span class="latest-date">{{ latestSummary.releaseDate ?? '-' }}</span>
            </template>
            <el-tag v-if="hasUpdate" type="danger" size="small" effect="dark">有更新</el-tag>
          </div>
          <div class="header-actions">
            <el-button size="small" :icon="Refresh" @click="onRefresh">刷新</el-button>
            <el-button type="primary" :icon="Plus" @click="openCreate">发布新版本</el-button>
          </div>
        </div>
      </template>

      <ReleaseTimeline v-if="list.length > 0" :list="list" @edit="onEdit" @publish="onPublish"
                       @offline="onOffline" @delete="onDelete" />
      <el-empty v-else description="还没有版本记录">
        <el-button type="primary" :icon="Plus" @click="openCreate">发布第一个版本</el-button>
      </el-empty>

      <el-pagination
        v-if="total > size"
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      />
    </el-card>

    <FeedbackDialog v-model="feedbackVisible" :app-version="APP_VERSION" />
    <ReleaseEditDialog v-model="editVisible" :release="editing" @saved="onSaved" />
  </div>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}
.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}
.latest-version {
  color: #2f6cff;
  font-size: 13px;
  font-weight: 600;
}
.latest-date {
  color: #909399;
  font-size: 12px;
}
.feedback-intro {
  padding: 4px 0;
}
.intro-main {
  margin: 0 0 6px;
  color: #303133;
  font-size: 14px;
  font-weight: 600;
}
.intro-sub {
  margin: 0;
  color: #606266;
  font-size: 13px;
  line-height: 1.8;
}
</style>
