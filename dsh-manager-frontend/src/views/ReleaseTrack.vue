<script setup lang="ts">
/**
 * 发版轨迹页。
 *
 * - 查询维度：关键词（版本号/标题）、版本状态、发布时间范围、是否包含草稿
 * - 双视图：时间线（阅读版本变更脉络）/ 表格（批量核对与操作）
 * - 版本管理：发布、编辑、下线、删除
 * - 新版本红点：进入本页即把最新版本标记为已读（状态存 localStorage，见 useReleaseUpdate）
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { deleteRelease, listReleases, offlineRelease, publishRelease } from '@/api/release'
import { listAppPackageDownloadLogs } from '@/api/appPackage'
import { useAuthStore } from '@/stores/auth'
import type { AppPackageDownloadLog, ReleaseNote, ReleaseStatus } from '@/types/api'
import { usePagination } from '@/composables/usePagination'
import { useReleaseUpdate } from '@/composables/useReleaseUpdate'
import ReleaseEditDialog from '@/components/release/ReleaseEditDialog.vue'
import ReleaseTimeline from '@/components/release/ReleaseTimeline.vue'
import AppPackagePanel from '@/components/release/AppPackagePanel.vue'
import TimerangePicker from '@/components/TimerangePicker.vue'
import { formatTime } from '@/utils/time'

/** 版本状态选项（与后端 ReleaseStatus 枚举一致） */
const STATUS_OPTIONS: { value: ReleaseStatus; label: string; type: 'success' | 'info' | 'warning' }[] = [
  { value: 'PUBLISHED', label: '已发布', type: 'success' },
  { value: 'DRAFT', label: '草稿', type: 'info' },
  { value: 'OFFLINE', label: '已下线', type: 'warning' },
]

const loading = ref(false)
const list = ref<ReleaseNote[]>([])
/** 主 Tab：发布说明 / 客户端安装包 */
const activeTab = ref<'notes' | 'packages'>('notes')
/** 视图模式：时间线 / 表格 */
const viewMode = ref<'timeline' | 'table'>('timeline')

const range = ref<[string, string] | null>(null)
const filters = reactive({
  keyword: '',
  status: undefined as ReleaseStatus | undefined,
  includeDraft: true,
})

const { hasUpdate, loadLatest, markRead } = useReleaseUpdate()

const auth = useAuthStore()
/** 发版记录写操作统一由 release:record:manage 控制；查询与展开对普通用户开放。 */
const canManageRecords = computed(() => auth.can('release:record:manage'))

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const res = await listReleases({
      page: p,
      size: s,
      keyword: filters.keyword.trim() || undefined,
      status: filters.status,
      includeDraft: filters.includeDraft,
      startTime: range.value?.[0],
      endTime: range.value?.[1],
    })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
})

/** 安装包下载记录（进入页面即加载） */
const downloadLogs = ref<AppPackageDownloadLog[]>([])
const downloadLogsLoading = ref(false)

async function loadDownloadLogs(): Promise<void> {
  downloadLogsLoading.value = true
  try {
    downloadLogs.value = await listAppPackageDownloadLogs(100)
  } catch {
    // 下载记录接口暂不可用时留空，不阻断发版轨迹主流程
    downloadLogs.value = []
  } finally {
    downloadLogsLoading.value = false
  }
}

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
  void loadDownloadLogs()
})

function onRefresh(): void {
  void reloadAll()
  void loadDownloadLogs()
}

function onSearch(): void {
  page.value = 1
  void load()
}

function onReset(): void {
  filters.keyword = ''
  filters.status = undefined
  filters.includeDraft = true
  range.value = null
  onSearch()
}

function statusTag(status: ReleaseStatus): { label: string; type: 'success' | 'info' | 'warning' } {
  return STATUS_OPTIONS.find((item) => item.value === status) ?? { label: status, type: 'info' }
}

function openCreate(): void {
  if (!canManageRecords.value) return
  editing.value = null
  editVisible.value = true
}

function onEdit(release: ReleaseNote): void {
  if (!canManageRecords.value) return
  editing.value = release
  editVisible.value = true
}

function onSaved(): void {
  void reloadAll()
}

async function onPublish(release: ReleaseNote): Promise<void> {
  if (!canManageRecords.value) return
  await publishRelease(release.id)
  ElMessage.success('发布成功')
  void reloadAll()
}

async function onOffline(release: ReleaseNote): Promise<void> {
  if (!canManageRecords.value) return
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
  if (!canManageRecords.value) return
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
    <el-tabs v-model="activeTab" class="release-tabs">
      <el-tab-pane label="发布说明" name="notes">
    <!-- 查询条件 -->
    <el-card class="page-card">
      <div class="filter-bar">
        <TimerangePicker v-model="range" @change="onSearch" />
        <el-input v-model="filters.keyword" placeholder="版本号 / 标题" clearable style="width: 180px"
                  @keyup.enter="onSearch" />
        <el-select v-model="filters.status" placeholder="版本状态" clearable style="width: 120px" @change="onSearch">
          <el-option v-for="item in STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-checkbox v-model="filters.includeDraft" @change="onSearch">包含草稿与已下线</el-checkbox>
        <el-button type="primary" :loading="loading" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </div>
    </el-card>

    <el-card class="page-card" v-loading="loading">
      <template #header>
        <div class="card-header">
          <div class="header-left">
            <span class="card-title">发版轨迹（{{ total }}）</span>
            <template v-if="latestSummary">
              <span class="latest-version">最新版本 v{{ latestSummary.version }}</span>
              <span class="latest-date">{{ latestSummary.releaseDate ?? '-' }}</span>
            </template>
            <el-tag v-if="hasUpdate" type="danger" size="small" effect="dark">有更新</el-tag>
          </div>
          <div class="header-actions">
            <el-radio-group v-model="viewMode" size="small">
              <el-radio-button value="timeline">时间线</el-radio-button>
              <el-radio-button value="table">表格</el-radio-button>
            </el-radio-group>
            <el-button size="small" :icon="Refresh" @click="onRefresh">刷新</el-button>
            <el-button v-if="canManageRecords" type="primary" :icon="Plus" @click="openCreate">发布新版本</el-button>
          </div>
        </div>
      </template>

      <template v-if="list.length > 0">
        <ReleaseTimeline v-if="viewMode === 'timeline'" :list="list" @edit="onEdit" @publish="onPublish"
                         @offline="onOffline" @delete="onDelete" />
        <el-table v-else :data="list" border stripe>
          <el-table-column label="版本号" min-width="130">
            <template #default="{ row }">
              <span class="table-version">v{{ row.version }}</span>
              <el-tag v-if="row.latest" type="primary" size="small" effect="dark" class="table-flag">最新</el-tag>
              <el-tag v-if="row.newFlag" type="danger" size="small" effect="plain" class="table-flag">NEW</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="title" label="版本标题" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">{{ row.title || '-' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="statusTag(row.status).type" size="small" effect="light">
                {{ row.statusLabel || statusTag(row.status).label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="releaseDate" label="发布日期" width="120">
            <template #default="{ row }">{{ row.releaseDate || '-' }}</template>
          </el-table-column>
          <el-table-column label="发布时间" min-width="170">
            <template #default="{ row }">{{ formatTime(row.publishTime) }}</template>
          </el-table-column>
          <el-table-column prop="createBy" label="创建人" min-width="110">
            <template #default="{ row }">{{ row.createBy || '-' }}</template>
          </el-table-column>
          <el-table-column label="最近更新" min-width="170">
            <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
          </el-table-column>
          <el-table-column v-if="canManageRecords" label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="onEdit(row)">编辑</el-button>
              <el-button v-if="row.status === 'PUBLISHED'" link type="warning" @click="onOffline(row)">下线</el-button>
              <el-button v-else link type="success" @click="onPublish(row)">发布</el-button>
              <el-button link type="danger" @click="onDelete(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else description="没有符合条件的版本记录">
        <el-button v-if="canManageRecords" type="primary" :icon="Plus" @click="openCreate">发布新版本</el-button>
      </el-empty>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next"
        style="margin-top: 16px; justify-content: flex-end"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      />
    </el-card>

    <ReleaseEditDialog v-model="editVisible" :release="editing" @saved="onSaved" />
      </el-tab-pane>
      <el-tab-pane label="安装包" name="packages">
        <AppPackagePanel v-if="activeTab === 'packages'" @changed="loadDownloadLogs" />
        <el-card v-if="activeTab === 'packages'" class="page-card download-card">
          <template #header>
            <div class="download-header">
              <span class="download-title">安装包下载记录（{{ downloadLogs.length }}）</span>
              <el-button size="small" :icon="Refresh" :loading="downloadLogsLoading" @click="loadDownloadLogs">
                刷新
              </el-button>
            </div>
          </template>
          <el-table v-loading="downloadLogsLoading" :data="downloadLogs" border stripe size="small" max-height="360">
            <el-table-column label="下载时间" min-width="170">
              <template #default="{ row }">{{ formatTime(row.downloadTime) }}</template>
            </el-table-column>
            <el-table-column label="用户" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">{{ row.userName || row.userSub || '-' }}</template>
            </el-table-column>
            <el-table-column label="版本" width="100">
              <template #default="{ row }">v{{ row.version }}</template>
            </el-table-column>
            <el-table-column label="平台 / 架构" width="140">
              <template #default="{ row }">{{ row.os }} · {{ row.arch || '通用' }}</template>
            </el-table-column>
            <el-table-column prop="fileName" label="文件名" min-width="160" show-overflow-tooltip />
            <el-table-column label="客户端 IP" width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.clientIp || '-' }}</template>
            </el-table-column>
            <el-table-column prop="userAgent" label="User-Agent" min-width="220" show-overflow-tooltip />
          </el-table>
          <el-empty v-if="!downloadLogsLoading && downloadLogs.length === 0" description="暂无下载记录" :image-size="80" />
        </el-card>
      </el-tab-pane>
    </el-tabs>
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
.table-version {
  font-weight: 600;
  color: #1f2a44;
}
.table-flag {
  margin-left: 6px;
}
.download-card {
  --el-card-padding: 16px;
}
.download-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.download-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}
</style>
