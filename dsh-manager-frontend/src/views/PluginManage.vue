<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import {
  deletePlugin,
  downloadPluginBlob,
  getPluginSetting,
  listPlugins,
  listPluginVersions,
  pullPlugin,
  savePluginSetting,
  setActivePluginVersion,
  updatePluginInfo,
  uploadPlugin,
  type CatalogItem,
  type PluginSetting as Setting,
  type PluginVersion,
} from '@/api/plugin'

const loading = ref(false)
const list = ref<CatalogItem[]>([])
const keyword = ref('')

async function load() {
  loading.value = true
  try {
    list.value = await listPlugins('server', keyword.value || undefined)
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

// ===== 上传 =====
const uploadVisible = ref(false)
const uploadForm = reactive({
  capCode: '',
  version: '',
  name: '',
  author: '',
  capType: 'PLUGIN',
  tags: '',
  cover: '',
})
const rawFile = ref<File | null>(null)

function openUpload() {
  uploadForm.capCode = ''
  uploadForm.version = ''
  uploadForm.name = ''
  uploadForm.author = ''
  uploadForm.capType = 'PLUGIN'
  uploadForm.tags = ''
  uploadForm.cover = ''
  rawFile.value = null
  uploadVisible.value = true
}

function onUploadChange(file: UploadFile) {
  rawFile.value = (file.raw as File | undefined) ?? null
}

async function submitUpload() {
  if (!uploadForm.capCode || !uploadForm.version) {
    ElMessage.warning('请填写能力码与版本')
    return
  }
  if (!rawFile.value) {
    ElMessage.warning('请选择 .tgz 插件包')
    return
  }
  const fd = new FormData()
  fd.append('file', rawFile.value)
  fd.append('capCode', uploadForm.capCode)
  fd.append('version', uploadForm.version)
  fd.append('name', uploadForm.name || uploadForm.capCode)
  fd.append('author', uploadForm.author)
  fd.append('capType', uploadForm.capType)
  fd.append('tags', uploadForm.tags)
  fd.append('cover', uploadForm.cover)
  try {
    await uploadPlugin(fd)
    ElMessage.success('上传成功')
    uploadVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 一键拉取 =====
const pullVisible = ref(false)
const pullForm = reactive({ capCode: '', version: '', pkg: '', sourceUrl: '' })

function openPull() {
  pullForm.capCode = ''
  pullForm.version = ''
  pullForm.pkg = ''
  pullForm.sourceUrl = ''
  pullVisible.value = true
}

async function submitPull() {
  if (!pullForm.capCode || !pullForm.version) {
    ElMessage.warning('请填写能力码与版本')
    return
  }
  try {
    await pullPlugin({
      capCode: pullForm.capCode,
      version: pullForm.version,
      pkg: pullForm.pkg || undefined,
      sourceUrl: pullForm.sourceUrl || undefined,
    })
    ElMessage.success('拉取成功（已缓存到管控端）')
    pullVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 编辑信息 =====
const editVisible = ref(false)
const editForm = reactive<Partial<CatalogItem>>({})

function openEdit(row: CatalogItem) {
  Object.assign(editForm, row)
  editVisible.value = true
}

async function submitEdit() {
  try {
    await updatePluginInfo({
      id: editForm.id,
      capCode: editForm.capCode,
      version: editForm.version,
      name: editForm.name,
      description: editForm.description,
      author: editForm.author,
      tags: editForm.tags,
      cover: editForm.cover,
      downloadUrl: editForm.downloadUrl,
      installMethod: editForm.installMethod,
      status: editForm.status,
    })
    ElMessage.success('更新成功')
    editVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 删除 =====
async function onDelete(row: CatalogItem) {
  try {
    await ElMessageBox.confirm(`确认删除「${row.capCode}」及其所有版本包？`, '提示', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deletePlugin(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 下载（管理员取回已存储包） =====
function saveBlob(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  URL.revokeObjectURL(url)
}

async function onDownload(row: CatalogItem) {
  try {
    const blob = await downloadPluginBlob(row.capCode, row.version)
    saveBlob(blob, `${row.capCode}-${row.version || 'latest'}.tgz`)
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 历史版本（模型 A：一个能力码只上架一个版本，旧包保留可下载 / 可回滚） =====
const versionsVisible = ref(false)
const versionsLoading = ref(false)
const versionCapCode = ref('')
const versionRows = ref<PluginVersion[]>([])

function formatSize(bytes?: number): string {
  if (!bytes) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

async function loadVersions() {
  versionsLoading.value = true
  try {
    versionRows.value = await listPluginVersions(versionCapCode.value)
  } catch {
    /* 拦截器已提示 */
  } finally {
    versionsLoading.value = false
  }
}

async function openVersions(row: CatalogItem) {
  versionCapCode.value = row.capCode
  versionRows.value = []
  versionsVisible.value = true
  await loadVersions()
}

async function onDownloadVersion(row: PluginVersion) {
  try {
    const blob = await downloadPluginBlob(row.capCode, row.version)
    saveBlob(blob, row.fileName || `${row.capCode}-${row.version}.tgz`)
  } catch {
    /* 拦截器已提示 */
  }
}

async function onSwitchActive(row: PluginVersion) {
  if (row.active) return
  try {
    await ElMessageBox.confirm(
      `把「${row.capCode}」的上架版本切换到 ${row.version}？客户端市场将只展示这个版本，其它版本仍保留在管控端。`,
      '提示',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await setActivePluginVersion(row.capCode, row.version)
    ElMessage.success('已切换上架版本')
    await loadVersions()
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 分发设置 =====
const setting = reactive<Setting>({ sourceBaseUrl: '', storagePath: '' })
const settingLoading = ref(false)

async function loadSetting() {
  settingLoading.value = true
  try {
    const s = await getPluginSetting()
    setting.sourceBaseUrl = s.sourceBaseUrl
    setting.storagePath = s.storagePath
  } catch {
    /* 拦截器已提示 */
  } finally {
    settingLoading.value = false
  }
}

async function saveSetting() {
  try {
    const s = await savePluginSetting({
      sourceBaseUrl: setting.sourceBaseUrl || undefined,
      storagePath: setting.storagePath || undefined,
    })
    setting.sourceBaseUrl = s.sourceBaseUrl
    setting.storagePath = s.storagePath
    ElMessage.success('设置已保存')
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  void load()
  void loadSetting()
})
</script>

<template>
  <el-tabs type="border-card">
    <el-tab-pane label="插件包管理">
      <div class="toolbar">
        <el-input
          v-model="keyword"
          placeholder="按能力码/名称搜索"
          clearable
          style="width: 240px"
          @keyup.enter="load"
        />
        <el-button type="primary" @click="load">查询</el-button>
        <el-button type="success" @click="openPull">一键拉取</el-button>
        <el-button type="primary" @click="openUpload">上传插件包</el-button>
      </div>
      <div class="hint" style="margin-bottom: 10px">
        同一能力码在市场上只上架一个版本；上传或拉取新版本会自动切换。旧包仍保存在管控端，可在「版本」里下载或切回上架。
      </div>

      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="capCode" label="能力码" min-width="160" />
        <el-table-column prop="name" label="名称" min-width="140" />
        <el-table-column prop="version" label="版本" width="110" />
        <el-table-column prop="author" label="作者" width="120" />
        <el-table-column prop="installMethod" label="分发方式" width="110">
          <template #default="{ row }">
            <el-tag :type="row.installMethod === 'server' ? 'success' : 'info'">
              {{ row.installMethod }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="tags" label="标签" min-width="140" />
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">
              {{ row.status === 1 ? '上架' : '下架' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openVersions(row)">版本</el-button>
            <el-button link type="primary" @click="onDownload(row)">下载</el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-tab-pane>

    <el-tab-pane label="分发设置">
      <el-form :model="setting" label-width="140px" style="max-width: 640px" v-loading="settingLoading">
        <el-form-item label="插件源地址">
          <el-input v-model="setting.sourceBaseUrl" placeholder="如 https://registry.npmjs.org" />
          <div class="hint">npm registry 基址，拉取/回源按 {base}/{包}/-/{包}-{版本}.tgz 取包</div>
        </el-form-item>
        <el-form-item label="本地存储路径">
          <el-input v-model="setting.storagePath" placeholder="如 ./data/plugins" />
          <div class="hint">管控端存放插件 .tgz 的根目录（相对或绝对路径）</div>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="saveSetting">保存设置</el-button>
        </el-form-item>
      </el-form>
    </el-tab-pane>

    <!-- 上传对话框 -->
    <el-dialog v-model="uploadVisible" title="上传插件包" width="460px">
      <el-form label-width="90px">
        <el-form-item label="能力码" required>
          <el-input v-model="uploadForm.capCode" placeholder="如 dsh-wall-mcp-manager" />
        </el-form-item>
        <el-form-item label="版本" required>
          <el-input v-model="uploadForm.version" placeholder="如 0.2.0" />
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="uploadForm.name" />
        </el-form-item>
        <el-form-item label="作者">
          <el-input v-model="uploadForm.author" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="uploadForm.capType">
            <el-option label="插件 PLUGIN" value="PLUGIN" />
            <el-option label="技能 SKILL" value="SKILL" />
            <el-option label="配方 RECIPE" value="RECIPE" />
          </el-select>
        </el-form-item>
        <el-form-item label="标签">
          <el-input v-model="uploadForm.tags" placeholder="逗号分隔" />
        </el-form-item>
        <el-form-item label="封面">
          <el-input v-model="uploadForm.cover" placeholder="封面图 URL" />
        </el-form-item>
        <el-form-item label="包文件" required>
          <el-upload
            :auto-upload="false"
            :limit="1"
            :on-change="onUploadChange"
            :on-remove="() => (rawFile = null)"
          >
            <el-button>选择 .tgz</el-button>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" @click="submitUpload">上传</el-button>
      </template>
    </el-dialog>

    <!-- 一键拉取对话框 -->
    <el-dialog v-model="pullVisible" title="一键从源拉取" width="460px">
      <el-form label-width="90px">
        <el-form-item label="能力码" required>
          <el-input v-model="pullForm.capCode" />
        </el-form-item>
        <el-form-item label="版本" required>
          <el-input v-model="pullForm.version" />
        </el-form-item>
        <el-form-item label="npm 包名">
          <el-input v-model="pullForm.pkg" placeholder="默认同能力码，scoped 填 @scope/name" />
        </el-form-item>
        <el-form-item label="显式 URL">
          <el-input v-model="pullForm.sourceUrl" placeholder="可选，覆盖上面的拼接" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pullVisible = false">取消</el-button>
        <el-button type="primary" @click="submitPull">拉取</el-button>
      </template>
    </el-dialog>

    <!-- 编辑信息对话框 -->
    <el-dialog v-model="editVisible" title="编辑插件信息" width="460px">
      <el-form label-width="90px">
        <el-form-item label="名称">
          <el-input v-model="editForm.name" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="editForm.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="作者">
          <el-input v-model="editForm.author" />
        </el-form-item>
        <el-form-item label="标签">
          <el-input v-model="editForm.tags" />
        </el-form-item>
        <el-form-item label="封面">
          <el-input v-model="editForm.cover" />
        </el-form-item>
        <el-form-item label="下载地址">
          <el-input v-model="editForm.downloadUrl" />
        </el-form-item>
        <el-form-item label="分发方式">
          <el-select v-model="editForm.installMethod">
            <el-option label="管控端 server" value="server" />
            <el-option label="市场 market" value="market" />
            <el-option label="npm" value="npm" />
            <el-option label="git" value="git" />
            <el-option label="手动 manual" value="manual" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="editForm.status">
            <el-option label="上架" :value="1" />
            <el-option label="下架" :value="0" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 历史版本对话框 -->
    <el-dialog v-model="versionsVisible" :title="`历史版本 · ${versionCapCode}`" width="780px">
      <el-table :data="versionRows" v-loading="versionsLoading" border stripe>
        <el-table-column prop="version" label="版本" width="150">
          <template #default="{ row }">
            <span>{{ row.version }}</span>
            <el-tag v-if="row.active" type="success" size="small" style="margin-left: 6px">当前上架</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fileName" label="文件名" min-width="210" show-overflow-tooltip />
        <el-table-column label="大小" width="100">
          <template #default="{ row }">{{ formatSize(row.sizeBytes) }}</template>
        </el-table-column>
        <el-table-column label="来源" width="110">
          <template #default="{ row }">
            <el-tag :type="row.sourceType === 'mirror' ? 'info' : 'success'" size="small">
              {{ row.sourceType === 'mirror' ? '回源拉取' : '上传' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="存储时间" width="170" />
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="onDownloadVersion(row)">下载</el-button>
            <el-button link type="primary" :disabled="row.active" @click="onSwitchActive(row)">设为上架</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="hint" style="margin-top: 10px">
        切换后客户端市场只展示该版本（在线客户端会收到实时通知；离线客户端在启动或下次定时同步后生效）。
      </div>
      <template #footer>
        <el-button @click="versionsVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </el-tabs>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-top: 2px;
}
</style>
