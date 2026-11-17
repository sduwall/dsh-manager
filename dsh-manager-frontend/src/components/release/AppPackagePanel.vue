<script setup lang="ts">
/**
 * 客户端安装包管理（发版轨迹页的「安装包」Tab）。
 *
 * 管控端上传 exe/msi/dmg/AppImage 等安装程序，服务端按 version + os + arch
 * 落盘并计算 sha256；只有「已发布」的包会被 /latest 下发给客户端，
 * 客户端校验摘要后才拉起安装。与插件市场的 tarball 完全隔离。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Upload } from '@element-plus/icons-vue'
import {
  deleteAppPackage,
  listAppPackages,
  offlineAppPackage,
  publishAppPackage,
  uploadAppPackage,
} from '@/api/appPackage'
import type { AppPackageItem } from '@/types/api'
import { useAuthStore } from '@/stores/auth'

/** 上传 / 发布 / 下线成功后通知父组件刷新下载记录等联动数据 */
const emit = defineEmits<{ changed: [] }>()

const OS_OPTIONS = [
  { value: 'windows', label: 'Windows', ext: '.exe / .msi' },
  { value: 'macos', label: 'macOS', ext: '.app.tar.gz / .dmg' },
  { value: 'linux', label: 'Linux', ext: '.AppImage / .deb' },
]
const ARCH_OPTIONS = [
  { value: 'x86_64', label: 'x86_64' },
  { value: 'aarch64', label: 'aarch64' },
  { value: '', label: '通用（不限架构）' },
]

const loading = ref(false)
const uploading = ref(false)
const list = ref<AppPackageItem[]>([])
const file = ref<File | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const loadError = ref<string | null>(null)

const form = reactive({
  version: '',
  os: 'windows',
  arch: 'x86_64',
  notes: '',
  mandatory: false,
  publishNow: true,
})

const allowedExt = computed(
  () => OS_OPTIONS.find((item) => item.value === form.os)?.ext ?? '',
)

const auth = useAuthStore()
/** 普通用户只读；上传/发布/下线/删除需 release:package:manage。 */
const canManage = computed(() => auth.can('release:package:manage'))

const statusMeta: Record<string, { label: string; type: 'success' | 'info' | 'warning' }> = {
  PUBLISHED: { label: '已发布', type: 'success' },
  DRAFT: { label: '草稿', type: 'info' },
  OFFLINE: { label: '已下线', type: 'warning' },
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = null
  try {
    list.value = await listAppPackages()
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '安装包服务暂不可用，请稍后重试'
  } finally {
    loading.value = false
  }
}

function onRefresh(): void {
  void load()
}

onMounted(() => {
  void load()
})

function onFileChange(event: Event): void {
  const input = event.target as HTMLInputElement
  file.value = input.files?.[0] ?? null
}

function pickFile(): void {
  fileInput.value?.click()
}

function formatSize(bytes?: number): string {
  if (bytes == null) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

function shortSha(value?: string): string {
  return value ? `${value.slice(0, 12)}…` : '-'
}

async function submit(): Promise<void> {
  if (!canManage.value) return
  if (!form.version.trim()) {
    ElMessage.warning('请填写版本号')
    return
  }
  if (!file.value) {
    ElMessage.warning('请选择安装包文件')
    return
  }
  const fd = new FormData()
  fd.append('file', file.value)
  fd.append('version', form.version.trim())
  fd.append('os', form.os)
  fd.append('arch', form.arch)
  fd.append('notes', form.notes.trim())
  fd.append('mandatory', String(form.mandatory))
  fd.append('publishNow', String(form.publishNow))
  uploading.value = true
  try {
    const saved = await uploadAppPackage(fd)
    ElMessage.success(`已上传 ${saved.version} · ${saved.os}${saved.arch ? `/${saved.arch}` : ''}（${saved.status === 'PUBLISHED' ? '已发布' : '草稿'}）`)
    file.value = null
    if (fileInput.value) fileInput.value.value = ''
    form.notes = ''
    await load()
    emit('changed')
  } finally {
    uploading.value = false
  }
}

async function changeStatus(row: AppPackageItem, published: boolean): Promise<void> {
  if (!canManage.value) return
  if (published) await publishAppPackage(row.id)
  else await offlineAppPackage(row.id)
  ElMessage.success(published ? '已发布，客户端下次检查即可收到' : '已下线')
  await load()
  emit('changed')
}

async function onDelete(row: AppPackageItem): Promise<void> {
  if (!canManage.value) return
  try {
    await ElMessageBox.confirm(
      `确认删除 ${row.version} · ${row.os} 的安装包？记录与磁盘文件都会被移除。`,
      '删除安装包',
      { type: 'warning' },
    )
  } catch {
    return
  }
  await deleteAppPackage(row.id)
  ElMessage.success('已删除')
  await load()
}
</script>

<template>
  <div class="app-package-panel">
    <el-alert v-if="loadError" type="error" :closable="false" show-icon class="package-tip">
      <template #title>安装包列表加载失败</template>
      {{ loadError }}
    </el-alert>
    <el-alert type="info" :closable="false" show-icon class="package-tip">
      <template #title>上传后请「发布」，客户端检查更新时会优先从这里取包，下载并校验 sha256 后再安装</template>
      平台与架构需与客户端一致（Windows x86_64 最常见）。同一版本 + 平台 + 架构重复上传会覆盖原包。
      未勾选「立即发布」时存为草稿，客户端不会收到。Gitee / GitHub Release 仍作为兜底源。
    </el-alert>

    <el-card v-if="canManage" class="package-card">
      <template #header>
        <div class="package-header">
          <span class="package-title">上传新版本安装包</span>
          <span class="package-ext">当前平台允许：{{ allowedExt }}</span>
        </div>
      </template>

      <el-form :model="form" label-width="88px" class="package-form">
        <div class="form-grid">
          <el-form-item label="版本号">
            <el-input v-model="form.version" placeholder="如 0.0.6" clearable />
          </el-form-item>
          <el-form-item label="平台">
            <el-select v-model="form.os" style="width: 100%">
              <el-option v-for="item in OS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="架构">
            <el-select v-model="form.arch" style="width: 100%">
              <el-option v-for="item in ARCH_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="安装包">
            <div class="file-row">
              <el-button :icon="Upload" @click="pickFile">选择文件</el-button>
              <span class="file-name">{{ file ? `${file.name}（${formatSize(file.size)}）` : '未选择文件' }}</span>
              <input ref="fileInput" type="file" class="hidden-file" @change="onFileChange" />
            </div>
          </el-form-item>
        </div>
        <el-form-item label="更新说明">
          <el-input v-model="form.notes" type="textarea" :rows="2" maxlength="500" show-word-limit
                    placeholder="选填，客户端更新提示中展示" />
        </el-form-item>
        <div class="form-actions">
          <el-checkbox v-model="form.publishNow">立即发布</el-checkbox>
          <el-checkbox v-model="form.mandatory">强制更新</el-checkbox>
          <el-button type="primary" :icon="Upload" :loading="uploading" @click="submit">上传</el-button>
        </div>
      </el-form>
    </el-card>
    <el-alert v-else type="info" :closable="false" show-icon class="package-tip">
      <template #title>当前账号仅可查看安装包</template>
      上传 / 发布 / 下线与删除需要「管理安装包」权限（release:package:manage）。
    </el-alert>

    <el-card class="package-card" v-loading="loading">
      <template #header>
        <div class="package-header">
          <span class="package-title">安装包列表（{{ list.length }}）</span>
          <el-button :icon="Refresh" size="small" @click="onRefresh">刷新</el-button>
        </div>
      </template>

      <el-table :data="list" border stripe size="small">
        <el-table-column label="版本号" width="110">
          <template #default="{ row }"><span class="table-version">v{{ row.version }}</span></template>
        </el-table-column>
        <el-table-column label="平台 / 架构" width="150">
          <template #default="{ row }">{{ row.os }} · {{ row.arch || '通用' }}</template>
        </el-table-column>
        <el-table-column prop="fileName" label="文件名" min-width="200" show-overflow-tooltip />
        <el-table-column label="大小" width="100">
          <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="SHA-256" width="140">
          <template #default="{ row }"><span :title="row.sha256">{{ shortSha(row.sha256) }}</span></template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="(statusMeta[row.status] ?? statusMeta.DRAFT).type" size="small" effect="light">
              {{ (statusMeta[row.status] ?? statusMeta.DRAFT).label }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="强制" width="70">
          <template #default="{ row }">{{ row.mandatory ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'PUBLISHED'" link type="warning" @click="changeStatus(row, false)">下线</el-button>
            <el-button v-else link type="success" @click="changeStatus(row, true)">发布</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="list.length === 0" description="还没有上传安装包" :image-size="80" />
    </el-card>
  </div>
</template>

<style scoped>
.app-package-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.package-tip {
  line-height: 1.7;
}
.package-card {
  --el-card-padding: 16px;
}
.package-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.package-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}
.package-ext {
  font-size: 12px;
  color: #909399;
}
.package-form {
  margin-top: 4px;
}
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 24px;
}
.file-row {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.file-name {
  font-size: 12px;
  color: #606266;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hidden-file {
  display: none;
}
.form-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 20px;
}
.table-version {
  font-weight: 600;
  color: #1f2a44;
}
</style>
