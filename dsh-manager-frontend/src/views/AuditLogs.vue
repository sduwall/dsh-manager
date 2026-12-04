<script setup lang="ts">
/**
 * 变更操作审计。
 *
 * 覆盖所有管理端写操作：插件/技能/配方/工作台/模型/发版/用户/角色/菜单/通用配置，
 * 以及上下架、上传、审核、生效这些具体动作。记录由后端过滤器统一产生，
 * 本页不提供删除/修改——审计必须只追加。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { TableInstance } from 'element-plus'
import {
  auditIdsParam,
  exportAuditLogs,
  getAuditLog,
  pageAuditLogs,
  type AuditLogItem,
} from '@/api/audit'
import { usePageSizeOptions } from '@/composables/usePagination'

const loading = ref(false)
const rows = ref<AuditLogItem[]>([])
const total = ref(0)
const page = ref(1)
/** 每页候选行数取通用配置，默认 10 */
const pageSizes = usePageSizeOptions()
const size = ref(pageSizes.value[0] ?? 10)
const exporting = ref(false)
const exportingSelected = ref(false)
const tableRef = ref<TableInstance>()
/** 勾选行（跨页保留，row-key=id + reserve-selection 生效）。 */
const selection = ref<AuditLogItem[]>([])
const selectedIds = computed(() => selection.value.map((row) => row.id))
const selectedCount = computed(() => selectedIds.value.length)
const modules = [
  { label: '全部模块', value: 'ALL' },
  { label: '插件', value: 'plugin' },
  { label: '技能', value: 'skill' },
  { label: '配方', value: 'recipe' },
  { label: '工作台', value: 'workspace' },
  { label: '模型', value: 'model' },
  { label: '发版', value: 'release' },
  { label: '安装包', value: 'app-package' },
  { label: '用户', value: 'user' },
  { label: '角色', value: 'role' },
  { label: '菜单', value: 'menu' },
  { label: '通用配置', value: 'general-setting' },
  { label: '版本修正', value: 'compat-fix' },
]
const actions = [
  { label: '全部动作', value: 'ALL' },
  { label: '新增', value: 'CREATE' },
  { label: '更新', value: 'UPDATE' },
  { label: '删除', value: 'DELETE' },
  { label: '上架', value: 'PUBLISH' },
  { label: '下架', value: 'UNPUBLISH' },
  { label: '上传', value: 'UPLOAD' },
  { label: '审核', value: 'REVIEW' },
  { label: '生效', value: 'APPLY' },
]
const module = ref('ALL')
const action = ref('ALL')
const result = ref('ALL')
const operator = ref('')
const keyword = ref('')
const range = ref<[string, string] | null>(null)

const detailVisible = ref(false)
const detail = ref<AuditLogItem | null>(null)

function tagType(r?: string) {
  return r === 'FAIL' ? 'danger' : 'success'
}

async function load() {
  loading.value = true
  try {
    const res = await pageAuditLogs({
      module: module.value,
      action: action.value,
      result: result.value,
      operator: operator.value.trim() || undefined,
      keyword: keyword.value.trim() || undefined,
      from: range.value?.[0],
      to: range.value?.[1],
      page: page.value,
      size: size.value,
    })
    rows.value = res.list
    total.value = res.total
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  // 筛选口径变了，旧的勾选不再属于同一批数据：清掉，避免「看着是新条件、
  // 导出的却是上一批勾选」。
  tableRef.value?.clearSelection()
  selection.value = []
  void load()
}

function onSelectionChange(picked: AuditLogItem[]) {
  selection.value = picked
}

function clearSelection() {
  tableRef.value?.clearSelection()
  selection.value = []
}

/** 把导出的二进制落成下载，两条导出路径共用。 */
function downloadCsv(blob: Blob, prefix: string) {
  // 兜底：拿到空值（例如取错响应体）时给一句能看懂的话，而不是 createObjectURL 的原始异常。
  if (!(blob instanceof Blob) || blob.size === 0) {
    throw new Error('导出接口没有返回文件内容')
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${prefix}-${new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

/** 导出当前筛选条件下的全部记录（最多 export-max-rows 条，后端限制）。 */
async function exportCsv() {
  exporting.value = true
  try {
    const blob = await exportAuditLogs({
      module: module.value,
      action: action.value,
      result: result.value,
      operator: operator.value.trim() || undefined,
      keyword: keyword.value.trim() || undefined,
      from: range.value?.[0],
      to: range.value?.[1],
    })
    downloadCsv(blob, 'audit')
    ElMessage.success('已开始下载')
  } catch (e) {
    ElMessage.error(e instanceof Error ? `导出失败：${e.message}` : '导出失败，请缩小时间范围后重试')
  } finally {
    exporting.value = false
  }
}

/** 只导出勾选的记录（勾选即最终口径，忽略筛选条件）。 */
async function exportSelected() {
  const ids = auditIdsParam(selectedIds.value)
  if (!ids) {
    ElMessage.warning('请先勾选要导出的记录')
    return
  }
  exportingSelected.value = true
  try {
    const blob = await exportAuditLogs({ ids })
    downloadCsv(blob, 'audit-selected')
    ElMessage.success(`已导出 ${selectedCount.value} 条`)
  } catch (e) {
    ElMessage.error(e instanceof Error ? `导出选中记录失败：${e.message}` : '导出选中记录失败')
  } finally {
    exportingSelected.value = false
  }
}

async function openDetail(row: AuditLogItem) {
  try {
    detail.value = await getAuditLog(row.id)
    detailVisible.value = true
  } catch {
    ElMessage.error('审计详情加载失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <el-card shadow="never">
      <div class="toolbar">
        <el-select v-model="module" style="width: 130px" @change="search">
          <el-option v-for="m in modules" :key="m.value" :label="m.label" :value="m.value" />
        </el-select>
        <el-select v-model="action" style="width: 120px" @change="search">
          <el-option v-for="a in actions" :key="a.value" :label="a.label" :value="a.value" />
        </el-select>
        <el-select v-model="result" style="width: 110px" @change="search">
          <el-option label="全部结果" value="ALL" />
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAIL" />
        </el-select>
        <el-input v-model="operator" style="width: 160px" placeholder="操作人" clearable @keyup.enter="search" />
        <el-input v-model="keyword" style="width: 200px" placeholder="路径 / 请求体关键字" clearable @keyup.enter="search" />
        <el-date-picker
          v-model="range"
          type="datetimerange"
          value-format="YYYY-MM-DD HH:mm:ss"
          start-placeholder="开始"
          end-placeholder="结束"
          style="width: 340px"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button :loading="exporting" @click="exportCsv">导出全部（当前筛选）</el-button>
        <el-button
          type="success"
          plain
          :loading="exportingSelected"
          :disabled="selectedCount === 0"
          @click="exportSelected"
        >
          导出选中{{ selectedCount > 0 ? `（${selectedCount}）` : '' }}
        </el-button>
        <span v-if="selectedCount > 0" class="selection-hint">
          已勾选 {{ selectedCount }} 条
          <el-button link type="primary" @click="clearSelection">清空</el-button>
        </span>
      </div>

      <el-table
        ref="tableRef"
        :data="rows"
        v-loading="loading"
        border
        stripe
        row-key="id"
        @selection-change="onSelectionChange"
      >
        <!-- 勾选列：表头复选框 = 全选当前页；配合 row-key + reserve-selection，
             翻页勾选会累积，跨页选好一次导出。 -->
        <el-table-column type="selection" width="44" fixed="left" reserve-selection />
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column label="模块" width="110">
          <template #default="{ row }">{{ row.moduleLabel || row.module }}</template>
        </el-table-column>
        <el-table-column label="动作" width="85">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.actionLabel || row.action }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="目标" min-width="220">
          <template #default="{ row }">
            <span class="mono">{{ row.requestMethod }} {{ row.requestUri }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="130">
          <template #default="{ row }">
            <span v-if="row.actorType === 'ADMIN'">{{ row.operatorName || row.operatorSub }}</span>
            <el-tag v-else size="small" type="info">{{ row.actorType === 'CLIENT' ? '客户端' : row.actorType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="clientIp" label="IP" width="130" />
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="tagType(row.result)" size="small">{{ row.result === 'FAIL' ? '失败' : '成功' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="80">
          <template #default="{ row }">{{ row.durationMs }}ms</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 12px; justify-content: flex-end"
        @current-change="load"
        @size-change="page = 1; load()"
      />
    </el-card>

    <el-dialog v-model="detailVisible" title="审计详情" width="720px">
      <div v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="时间">{{ detail.createTime }}</el-descriptions-item>
          <el-descriptions-item label="结果">
            <el-tag :type="tagType(detail.result)" size="small">
              {{ detail.result === 'FAIL' ? '失败' : '成功' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="模块">
            {{ detail.moduleLabel }}（{{ detail.module }}）
          </el-descriptions-item>
          <el-descriptions-item label="动作">{{ detail.actionLabel }}（{{ detail.action }}）</el-descriptions-item>
          <el-descriptions-item label="操作人">
            {{ detail.operatorName || '—' }}
            <span class="sub">（{{ detail.actorType }} {{ detail.operatorSub }}）</span>
          </el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.clientIp }}</el-descriptions-item>
          <el-descriptions-item label="请求">{{ detail.requestMethod }} {{ detail.requestUri }}</el-descriptions-item>
          <el-descriptions-item label="耗时">{{ detail.durationMs }} ms / HTTP {{ detail.httpStatus }}</el-descriptions-item>
          <el-descriptions-item label="User-Agent" :span="2">{{ detail.userAgent || '—' }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.errorMessage" label="失败原因" :span="2">
            {{ detail.errorMessage }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.queryString" label="查询串" :span="2">
            {{ detail.queryString }}
          </el-descriptions-item>
        </el-descriptions>
        <el-divider content-position="left">请求体（已脱敏）</el-divider>
        <pre class="body">{{ detail.requestBody || '（无请求体 / 文件上传不记录正文）' }}</pre>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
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
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}
.selection-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: #606266;
  font-size: 12px;
}
.sub {
  color: #909399;
  font-size: 12px;
}
.body {
  margin: 0;
  padding: 10px;
  background: #f5f7fa;
  border-radius: 4px;
  max-height: 320px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
}
</style>
