<script setup lang="ts">
/**
 * 能力包管理面板：插件 / 技能共用同一套上传、拉取、编辑、版本管理逻辑，
 * 由 capType prop 区分。PluginManage 页签分别为 PLUGIN / SKILL 各挂一个实例，
 * 两者状态（搜索词、列表、对话框）互不干扰。
 *
 * 目录条目上的 entryId 是「工作台引用标识」：PLUGIN=cordis entry id，
 * SKILL=技能目录名。工作台管理页按 capType 拉本列表，勾选时写入 entryId。
 */
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import {
  deletePlugin,
  downloadPluginBlob,
  listPlugins,
  listPluginVersions,
  parseAccessRule,
  pullPlugin,
  setActivePluginVersion,
  updatePluginInfo,
  uploadPlugin,
  type CatalogItem,
  type PluginVersion,
} from '@/api/plugin'
import AccessRuleEditor from '@/components/AccessRuleEditor.vue'
import { detectEntryIdFromTgz } from '@/utils/catalogEntryId'

const props = defineProps<{ capType: 'PLUGIN' | 'SKILL' }>()

/** 中文显示名，用于把「插件 / 技能」差别体现在文案上。 */
const label = props.capType === 'SKILL' ? '技能' : '插件'

/**
 * 一键拉取只针对插件：底层 pullFromRegistry 是按「npm 包名 + 版本」从 registry
 * 拼 tarball 地址拉取的，这只对作为 npm/cordis 包发布的插件成立。技能不是 npm
 * 包（它是 SKILL.md + 资源目录，靠上传本地打好的技能包分发），因此技能面板不
 * 提供「一键拉取」，只保留「上传技能包」。
 */
const canPullFromRegistry = props.capType === 'PLUGIN'

const loading = ref(false)
const list = ref<CatalogItem[]>([])
const keyword = ref('')

async function load() {
  loading.value = true
  try {
    list.value = await listPlugins('server', keyword.value || undefined, props.capType)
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
  capType: props.capType,
  entryId: '',
  tags: '',
  cover: '',
  accessRule: '',
})
const rawFile = ref<File | null>(null)

function openUpload() {
  uploadForm.capCode = ''
  uploadForm.version = ''
  uploadForm.name = ''
  uploadForm.author = ''
  uploadForm.capType = props.capType
  uploadForm.entryId = ''
  uploadForm.tags = ''
  uploadForm.cover = ''
  uploadForm.accessRule = ''
  rawFile.value = null
  uploadVisible.value = true
}

function onUploadChange(file: UploadFile) {
  rawFile.value = (file.raw as File | undefined) ?? null
}

const detectingEntryId = ref(false)

/** 从选中的 .tgz 里读出建议的 entryId（插件 cordis name / 技能目录名），用户仍可改。 */
async function detectEntryId() {
  if (!rawFile.value) {
    ElMessage.warning('请先选择包文件')
    return
  }
  detectingEntryId.value = true
  try {
    const id = await detectEntryIdFromTgz(rawFile.value, props.capType)
    if (!id) {
      ElMessage.warning(`未从包中识别到${label}引用 id，请手动填写`)
      return
    }
    uploadForm.entryId = id
    ElMessage.success(`已识别引用 id：${id}`)
  } catch (e) {
    ElMessage.warning(e instanceof Error ? e.message : '自动识别失败，请手动填写')
  } finally {
    detectingEntryId.value = false
  }
}

async function submitUpload() {
  if (!uploadForm.capCode || !uploadForm.version) {
    ElMessage.warning('请填写能力码与版本')
    return
  }
  if (!rawFile.value) {
    ElMessage.warning(`请选择 .tgz ${label}包`)
    return
  }
  const fd = new FormData()
  fd.append('file', rawFile.value)
  fd.append('capCode', uploadForm.capCode)
  fd.append('version', uploadForm.version)
  fd.append('name', uploadForm.name || uploadForm.capCode)
  fd.append('author', uploadForm.author)
  fd.append('capType', uploadForm.capType)
  fd.append('entryId', uploadForm.entryId)
  fd.append('tags', uploadForm.tags)
  fd.append('cover', uploadForm.cover)
  fd.append('accessRule', uploadForm.accessRule)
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
const pullForm = reactive({
  capCode: '',
  version: '',
  pkg: '',
  sourceUrl: '',
  capType: props.capType,
  entryId: '',
})

function openPull() {
  pullForm.capCode = ''
  pullForm.version = ''
  pullForm.pkg = ''
  pullForm.sourceUrl = ''
  pullForm.capType = props.capType
  pullForm.entryId = ''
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
      capType: pullForm.capType,
      entryId: pullForm.entryId || undefined,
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

// 访问条件编辑态：上传 / 编辑两个弹窗共用 AccessRuleEditor，值为 AccessRule JSON。
const editRuleJson = ref('')

function hasAccessRule(row: CatalogItem): boolean {
  return parseAccessRule(row.accessRule).conditions.some((c) => c.values && c.values.length > 0)
}

function openEdit(row: CatalogItem) {
  Object.assign(editForm, row)
  editRuleJson.value = row.accessRule ?? ''
  editVisible.value = true
}

async function submitEdit() {
  try {
    await updatePluginInfo({
      id: editForm.id,
      // V23 拆表后 id 在插件表/技能表各自独立自增，仅靠 id 定位会串表：
      // 技能 id=5 与插件 id=5 同时存在时，不带 capType 会按插件表查到错误记录并覆盖。
      // 必须显式带上面板所属类型，后端 updateCatalogInfo 按 capType 选表定位。
      capType: props.capType,
      capCode: editForm.capCode,
      entryId: editForm.entryId,
      version: editForm.version,
      name: editForm.name,
      description: editForm.description,
      author: editForm.author,
      tags: editForm.tags,
      cover: editForm.cover,
      downloadUrl: editForm.downloadUrl,
      installMethod: editForm.installMethod,
      status: editForm.status,
      accessRule: editRuleJson.value,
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
    await deletePlugin(row.id, props.capType)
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
    const blob = await downloadPluginBlob(row.capCode, row.version, props.capType)
    saveBlob(blob, `${row.capCode}-${row.version || 'latest'}.tgz`)
  } catch {
    /* 拦截器已提示 */
  }
}

// ===== 历史版本 =====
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
    versionRows.value = await listPluginVersions(versionCapCode.value, props.capType)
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
    const blob = await downloadPluginBlob(row.capCode, row.version, props.capType)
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
    await setActivePluginVersion(row.capCode, row.version, props.capType)
    ElMessage.success('已切换上架版本')
    await loadVersions()
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => void load())

defineExpose({ load })
</script>

<template>
  <div>
    <div class="toolbar">
      <el-input
        v-model="keyword"
        placeholder="按能力码/名称搜索"
        clearable
        style="width: 240px"
        @keyup.enter="load"
      />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button v-if="canPullFromRegistry" type="success" @click="openPull">一键拉取</el-button>
      <el-button type="primary" @click="openUpload">上传{{ label }}包</el-button>
    </div>
    <div class="hint" style="margin-bottom: 10px">
      同一能力码在市场上只上架一个版本；上传或拉取新版本会自动切换。旧包仍保存在管控端，可在「版本」里下载或切回。
      <template v-if="capType === 'PLUGIN'">
        「工作台引用 id」填 cordis entry id（如 web-app），供「工作台管理」勾选时引用。插件可从 npm 源一键拉取或上传本地包。
      </template>
      <template v-else>
        「工作台引用 id」填技能目录名（如 voice-review），供「工作台管理」勾选时引用。技能不是 npm 包，请上传本地打好的技能包（含 SKILL.md）。
      </template>
    </div>

    <el-table :data="list" v-loading="loading" border stripe>
      <el-table-column prop="capCode" label="能力码" min-width="150" />
      <el-table-column prop="entryId" label="工作台引用 id" min-width="140">
        <template #default="{ row }">
          <span v-if="row.entryId" class="entry-id">{{ row.entryId }}</span>
          <span v-else class="sub-text">未关联</span>
        </template>
      </el-table-column>
      <el-table-column prop="name" label="名称" min-width="130" />
      <el-table-column prop="version" label="版本" width="105" />
      <el-table-column prop="author" label="作者" width="110" />
      <el-table-column prop="installMethod" label="分发方式" width="105">
        <template #default="{ row }">
          <el-tag :type="row.installMethod === 'server' ? 'success' : 'info'">
            {{ row.installMethod }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'danger'">
            {{ row.status === 1 ? '上架' : '下架' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="访问条件" width="100">
        <template #default="{ row }">
          <el-tag v-if="hasAccessRule(row)" type="warning" size="small">已限制</el-tag>
          <el-tag v-else type="info" size="small">不限制</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="updateTime" label="更新时间" width="165" />
      <el-table-column label="操作" width="250" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openVersions(row)">版本</el-button>
          <el-button link type="primary" @click="onDownload(row)">下载</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 上传对话框 -->
    <el-dialog v-model="uploadVisible" :title="`上传${label}包`" width="460px">
      <el-form label-width="100px">
        <el-form-item label="能力码" required>
          <el-input v-model="uploadForm.capCode" placeholder="如 dsh-wall-notifier" />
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
        <el-form-item label="工作台引用 id">
          <div class="entry-id-row">
            <el-input
              v-model="uploadForm.entryId"
              :placeholder="capType === 'SKILL' ? '技能目录名，如 voice-review' : 'cordis entry id，如 web-app'"
            />
            <el-button :disabled="!rawFile || detectingEntryId" @click="detectEntryId">
              {{ detectingEntryId ? '识别中…' : '从包识别' }}
            </el-button>
          </div>
          <div class="hint">
            供「工作台管理」勾选引用；{{
              capType === 'SKILL'
                ? '技能=含 SKILL.md 的目录名'
                : '插件=src/index.js 的 export const name（或包名去 scope）'
            }}。可点「从包识别」自动填写，留空可稍后在编辑里补。
          </div>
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
        <el-form-item label="访问条件">
          <AccessRuleEditor v-model="uploadForm.accessRule" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" @click="submitUpload">上传</el-button>
      </template>
    </el-dialog>

    <!-- 一键拉取对话框（插件专用：按 npm 包名从 registry 拉 tarball） -->
    <el-dialog v-model="pullVisible" title="一键从 npm 源拉取插件" width="460px">
      <el-form label-width="100px">
        <el-form-item label="能力码" required>
          <el-input v-model="pullForm.capCode" />
        </el-form-item>
        <el-form-item label="版本" required>
          <el-input v-model="pullForm.version" />
        </el-form-item>
        <el-form-item label="工作台引用 id">
          <el-input
            v-model="pullForm.entryId"
            :placeholder="capType === 'SKILL' ? '技能目录名，如 voice-review' : 'cordis entry id，如 web-app'"
          />
          <div class="hint">可与 npm 包名一致（@scope/name 去掉 scope），即 cordis 里使用的 entry id。</div>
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
    <el-dialog v-model="editVisible" :title="`编辑${label}信息`" width="460px">
      <el-form label-width="100px">
        <el-form-item label="名称">
          <el-input v-model="editForm.name" />
        </el-form-item>
        <el-form-item label="工作台引用 id">
          <el-input
            v-model="editForm.entryId"
            :placeholder="capType === 'SKILL' ? '技能目录名，如 voice-review' : 'cordis entry id，如 web-app'"
          />
          <div class="hint">供「工作台管理」勾选引用；留空则该条目不出现在勾选列表</div>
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

        <el-divider content-position="left">访问条件</el-divider>
        <AccessRuleEditor v-model="editRuleJson" />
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
  </div>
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
.entry-id-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.entry-id {
  font-family: monospace;
  font-size: 12px;
}
.sub-text {
  color: #c0c4cc;
  font-size: 12px;
}
</style>
