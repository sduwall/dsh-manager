<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createWorkspace,
  deleteWorkspace,
  getWorkspaceOptions,
  listWorkspaces,
  updateWorkspace,
  uploadWorkspaceIcon,
  type WorkspaceItem,
  type WorkspaceOptions,
} from '@/api/workspace'
import { listPlugins, type CatalogItem } from '@/api/plugin'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const loading = ref(false)
const list = ref<WorkspaceItem[]>([])
const options = ref<WorkspaceOptions>({ roles: [], users: [] })
const iconUploading = ref(false)

/**
 * 能否新增/改授权：全局 workspace:manage 或已能管理至少一个工作台。
 * 只有使用授权的用户 canGrant=false，只能查看列表。
 */
const canGrant = computed(
  () => auth.can('workspace:manage') || list.value.some((row) => row.canManage)
)

/**
 * 能力目录可选项：只取配置了「工作台引用 id」的条目。
 * PLUGIN 条目的 entryId 是 cordis entry id，SKILL 条目的 entryId 是技能目录名——
 * 它们才是 workspace.pluginIds / skills 需要的标识，绝不能用 capCode 顶替。
 */
interface CapabilityOption { value: string; label: string }
const pluginOptions = ref<CapabilityOption[]>([])
const skillOptions = ref<CapabilityOption[]>([])

async function loadCapabilityOptions() {
  try {
    const [plugins, skills] = await Promise.all([
      listPlugins(undefined, undefined, 'PLUGIN'),
      listPlugins(undefined, undefined, 'SKILL'),
    ])
    const toOptions = (items: CatalogItem[]): CapabilityOption[] =>
      items
        .filter((i) => i.status === 1 && i.entryId)
        .map((i) => ({
          value: (i.entryId as string).trim(),
          label: `${i.name || i.capCode}（${(i.entryId as string).trim()}）`,
        }))
    pluginOptions.value = toOptions(plugins)
    skillOptions.value = toOptions(skills)
  } catch {
    /* 拦截器已提示；候选为空时仍可手填 */
  }
}

/** 把已配置的 id 显示为「名称（id）」，未匹配到目录则原样显示。 */
function displayCapability(id: string, opts: CapabilityOption[]): string {
  const hit = opts.find((o) => o.value === id)
  return hit ? hit.label : id
}

function iconSrc(row: WorkspaceItem): string {
  return row.iconBase64 ? `data:image/png;base64,${row.iconBase64}` : ''
}

function userLabel(sub: string): string {
  const hit = options.value.users.find((u) => u.sub === sub)
  return hit ? `${hit.username || sub}（${hit.displayName || hit.sub}）` : sub
}

/** 按归属 profile 聚合的工作台数量（一个 profile 可挂多个工作台）。 */
const profileGroups = computed(() => {
  const counter = new Map<string, number>()
  for (const item of list.value) {
    const key = item.profileCode || '(未指定)'
    counter.set(key, (counter.get(key) ?? 0) + 1)
  }
  return Array.from(counter.entries())
    .map(([profile, count]) => ({ profile, count }))
    .sort((a, b) => b.count - a.count || a.profile.localeCompare(b.profile))
})

async function load() {
  loading.value = true
  try {
    list.value = await listWorkspaces()
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

// ===== 新增 / 编辑 =====
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const editingCanManage = ref(false)
const iconInput = ref<HTMLInputElement | null>(null)

interface WorkspaceForm {
  workspaceCode: string
  profileCode: string
  titleZh: string
  titleEn: string
  descZh: string
  descEn: string
  iconBase64: string
  manageRoles: string[]
  useRoles: string[]
  manageUsers: string[]
  useUsers: string[]
  sortOrder: number
  status: number
  pluginIds: string[]
  skills: string[]
}

function emptyForm(): WorkspaceForm {
  return {
    workspaceCode: '',
    profileCode: '',
    titleZh: '',
    titleEn: '',
    descZh: '',
    descEn: '',
    iconBase64: '',
    manageRoles: [],
    useRoles: [],
    manageUsers: [],
    useUsers: [],
    sortOrder: 0,
    status: 1,
    pluginIds: [],
    skills: [],
  }
}

const form = reactive<WorkspaceForm>(emptyForm())

function resetForm() {
  Object.assign(form, emptyForm())
  editingId.value = null
  editingCanManage.value = false
}

function openCreate() {
  if (!canGrant.value) return
  resetForm()
  editingCanManage.value = true
  dialogVisible.value = true
}

function openEdit(row: WorkspaceItem) {
  if (!row.canManage) return
  resetForm()
  editingId.value = row.id
  editingCanManage.value = row.canManage
  Object.assign(form, {
    workspaceCode: row.workspaceCode,
    profileCode: row.profileCode,
    titleZh: row.titleZh,
    titleEn: row.titleEn,
    descZh: row.descZh ?? '',
    descEn: row.descEn ?? '',
    iconBase64: row.iconBase64 ?? '',
    manageRoles: [...(row.manageRoles ?? [])],
    useRoles: [...(row.useRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useUsers: [...(row.useUsers ?? [])],
    sortOrder: row.sortOrder ?? 0,
    status: row.status ?? 1,
    // 已配置的 id 原样带入；目录里没有的历史 id 仍作为可删除的原始 tag 保留。
    pluginIds: [...(row.pluginIds ?? [])],
    skills: [...(row.skills ?? [])],
  })
  dialogVisible.value = true
}

/** 上传后由后端统一缩放为 64x64 PNG，前端只暂存 base64，保存工作台时一起落库。 */
async function onIconChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  iconUploading.value = true
  try {
    form.iconBase64 = await uploadWorkspaceIcon(file)
    ElMessage.success('图标已上传，统一按 64×64 展示')
  } catch {
    /* 拦截器已提示 */
  } finally {
    iconUploading.value = false
    input.value = ''
  }
}

async function submit() {
  if (
    !form.workspaceCode.trim() ||
    !form.profileCode.trim() ||
    !form.titleZh.trim() ||
    !form.titleEn.trim()
  ) {
    ElMessage.warning('工作台码、归属 Profile 与中英标题均为必填')
    return
  }
  if (editingId.value != null && !editingCanManage.value) {
    ElMessage.warning('只有该工作台的管理员可以编辑')
    return
  }
  const clean = (values: string[]) => values.map((v) => v.trim()).filter(Boolean)
  const base = {
    workspaceCode: form.workspaceCode.trim(),
    profileCode: form.profileCode.trim(),
    titleZh: form.titleZh.trim(),
    titleEn: form.titleEn.trim(),
    descZh: form.descZh.trim(),
    descEn: form.descEn.trim(),
    iconBase64: form.iconBase64,
    manageRoles: clean(form.manageRoles),
    useRoles: clean(form.useRoles),
    manageUsers: clean(form.manageUsers),
    useUsers: clean(form.useUsers),
    pluginIds: clean(form.pluginIds),
    skills: clean(form.skills),
    sortOrder: form.sortOrder,
    status: form.status,
  }
  try {
    if (editingId.value != null) {
      await updateWorkspace({ id: editingId.value, ...base, canManage: true, canUse: true })
      ElMessage.success('更新成功')
    } else {
      await createWorkspace(base)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function toggleStatus(row: WorkspaceItem) {
  if (!row.canManage) return
  const next = row.status === 1 ? 0 : 1
  try {
    await updateWorkspace({ ...row, status: next })
    ElMessage.success(next === 1 ? '已上架' : '已下架')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function onDelete(row: WorkspaceItem) {
  if (!row.canManage) return
  try {
    await ElMessageBox.confirm(
      `确认删除工作台「${row.titleZh}」（${row.workspaceCode}）？`,
      '提示',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteWorkspace(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  void load()
  void loadCapabilityOptions()
  getWorkspaceOptions()
    .then((data) => { options.value = data })
    .catch(() => { /* 候选加载失败时仍可手动输入角色/用户 sub */ })
})
</script>

<template>
  <div>
    <el-card class="page-card">
      <template #header>
        <div class="workspace-manage-head">
          <span>工作台目录（{{ list.length }}）</span>
          <el-button v-if="canGrant" type="primary" size="small" @click="openCreate">新增工作台</el-button>
        </div>
      </template>
      <div class="hint" style="margin-bottom: 10px">
        工作台是比 profile 更轻量的场景身份：<b>共享</b>归属 profile 的依赖（不重复安装），
        但启用插件、技能与会话存储相互隔离。同一个 profile 下可挂多个工作台，
        客户端同一时刻只启用其中一个。图标由管控端上传，统一按 64×64 固定尺寸展示。
      </div>
      <div class="hint" style="margin-bottom: 10px">
        授权口径：<b>管理</b>隐含<b>使用</b>；有使用权限的用户在客户端可切换、在管控端只能查看。
        四组授权全空的工作台，普通用户在客户端与管控端都看不到；全局
        <code>workspace:manage</code> 管理员可见可管全部。
      </div>
      <div v-if="profileGroups.length" class="hint" style="margin-bottom: 10px">
        按 Profile 分布：
        <el-tag
          v-for="group in profileGroups"
          :key="group.profile"
          size="small"
          :type="group.count > 1 ? 'warning' : 'info'"
          style="margin-right: 6px"
        >
          {{ group.profile }} · {{ group.count }} 个工作台
        </el-tag>
      </div>
      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column label="图标" width="72">
          <template #default="{ row }">
            <img v-if="iconSrc(row)" :src="iconSrc(row)" class="workspace-icon" :alt="row.titleZh" />
            <span v-else class="sub-text">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="workspaceCode" label="工作台码" min-width="140" />
        <el-table-column label="标题（中 / 英）" min-width="200">
          <template #default="{ row }">
            <div>{{ row.titleZh }}</div>
            <div class="sub-text">{{ row.titleEn }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="profileCode" label="归属 Profile" min-width="130" />
        <el-table-column label="我的权限" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.canManage" type="warning" size="small">管理</el-tag>
            <el-tag v-else-if="row.canUse" type="info" size="small">使用</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="授权" min-width="220">
          <template #default="{ row }">
            <div class="id-line">管理角色：{{ row.manageRoles?.join('、') || '—' }}</div>
            <div class="id-line">使用角色：{{ row.useRoles?.join('、') || '—' }}</div>
            <div class="id-line">管理用户：{{ (row.manageUsers || []).map(userLabel).join('、') || '—' }}</div>
            <div class="id-line">使用用户：{{ (row.useUsers || []).map(userLabel).join('、') || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="启用插件" min-width="220">
          <template #default="{ row }">
            <template v-if="row.pluginIds && row.pluginIds.length">
              <div v-for="p in row.pluginIds" :key="p" class="id-line">
                {{ displayCapability(p, pluginOptions) }}
              </div>
            </template>
            <span v-else class="sub-text">全量启用（不裁剪）</span>
          </template>
        </el-table-column>
        <el-table-column label="技能集" min-width="180">
          <template #default="{ row }">
            <template v-if="row.skills && row.skills.length">
              <div v-for="s in row.skills" :key="s" class="id-line">
                {{ displayCapability(s, skillOptions) }}
              </div>
            </template>
            <span v-else class="sub-text">默认技能根</span>
          </template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '上架' : '下架' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <template v-if="row.canManage">
              <el-button link type="primary" @click="toggleStatus(row)">
                {{ row.status === 1 ? '下架' : '上架' }}
              </el-button>
              <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
              <el-button link type="danger" @click="onDelete(row)">删除</el-button>
            </template>
            <span v-else class="sub-text">只读（有使用权限）</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId != null ? '编辑工作台' : '新增工作台'"
      width="760px"
    >
      <el-form label-width="120px">
        <el-form-item label="工作台图标">
          <div class="icon-editor">
            <img v-if="form.iconBase64" :src="`data:image/png;base64,${form.iconBase64}`" class="workspace-icon workspace-icon-form" alt="图标预览" />
            <span v-else class="sub-text">未上传</span>
            <input ref="iconInput" type="file" accept="image/*" class="hidden-file" @change="onIconChange" />
            <el-button size="small" :loading="iconUploading" @click="iconInput?.click()">
              上传图片
            </el-button>
            <el-button v-if="form.iconBase64" size="small" @click="form.iconBase64 = ''">清除</el-button>
            <span class="hint">任意图片，服务端统一裁为 64×64 PNG；清除后保存即移除图标。</span>
          </div>
        </el-form-item>
        <el-form-item label="工作台码" required>
          <el-input
            v-model="form.workspaceCode"
            placeholder="如 wall-voice-review，唯一"
            :disabled="editingId != null"
          />
        </el-form-item>
        <el-form-item label="归属 Profile" required>
          <el-input v-model="form.profileCode" placeholder="如 wall-web，共享其依赖" />
          <div class="hint">工作台共享该 profile 的 node_modules，切换工作台无需重装依赖</div>
        </el-form-item>
        <el-form-item label="中文标题" required>
          <el-input v-model="form.titleZh" />
        </el-form-item>
        <el-form-item label="英文标题" required>
          <el-input v-model="form.titleEn" />
        </el-form-item>
        <el-form-item label="中文描述">
          <el-input v-model="form.descZh" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="英文描述">
          <el-input v-model="form.descEn" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="管理角色">
          <el-select v-model="form.manageRoles" multiple filterable allow-create default-first-option style="width: 100%" placeholder="角色编码；命中即可管理该工作台">
            <el-option v-for="role in options.roles" :key="role" :label="role" :value="role" />
          </el-select>
        </el-form-item>
        <el-form-item label="使用角色">
          <el-select v-model="form.useRoles" multiple filterable allow-create default-first-option style="width: 100%" placeholder="角色编码；命中即可使用但不可管理">
            <el-option v-for="role in options.roles" :key="role" :label="role" :value="role" />
          </el-select>
        </el-form-item>
        <el-form-item label="管理用户">
          <el-select v-model="form.manageUsers" multiple filterable style="width: 100%" placeholder="可批量选择；用户 sub 命中即可管理">
            <el-option
              v-for="user in options.users"
              :key="user.sub"
              :label="`${user.username || user.sub}（${user.displayName || user.sub}）`"
              :value="user.sub"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="使用用户">
          <el-select v-model="form.useUsers" multiple filterable style="width: 100%" placeholder="可批量选择；仅可使用，管控端只读">
            <el-option
              v-for="user in options.users"
              :key="user.sub"
              :label="`${user.username || user.sub}（${user.displayName || user.sub}）`"
              :value="user.sub"
            />
          </el-select>
          <div class="hint">同一用户可同时出现在管理与使用列表；管理授权自动包含使用权。</div>
        </el-form-item>
        <el-form-item label="启用插件">
          <el-select
            v-model="form.pluginIds"
            multiple
            filterable
            allow-create
            default-first-option
            reserve-keyword
            style="width: 100%"
            placeholder="从目录勾选 cordis 插件，或直接输入插件 id 后回车"
          >
            <el-option
              v-for="opt in pluginOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
          <div class="hint">
            优先从「插件管理」里配了「工作台引用 id」的条目勾选；内置插件（如 web-app）可直接输入。
            填写后只启用列出的插件，其余按 id 禁用；留空表示不裁剪（全量启用父 profile 的插件）。
            <span v-if="!pluginOptions.length" class="warn-text">
              当前目录没有可选的插件（需先在「插件管理 → 插件」里给条目填「工作台引用 id」）。
            </span>
          </div>
        </el-form-item>
        <el-form-item label="技能集">
          <el-select
            v-model="form.skills"
            multiple
            filterable
            allow-create
            default-first-option
            reserve-keyword
            style="width: 100%"
            placeholder="从目录勾选技能，或直接输入技能目录名后回车"
          >
            <el-option
              v-for="opt in skillOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
          <div class="hint">
            优先从「技能管理」里配了「工作台引用 id」的条目勾选；也可直接输入技能目录名。
            工作台只可见列出的技能目录；留空表示沿用默认技能根。
          </div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" />
          <div class="hint">数字越小越靠前</div>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 140px">
            <el-option label="上架" :value="1" />
            <el-option label="下架" :value="0" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="iconUploading" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.workspace-manage-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}
.warn-text {
  color: #e6a23c;
}
.sub-text {
  color: #909399;
  font-size: 12px;
}
.id-line {
  font-size: 12px;
  line-height: 1.6;
  word-break: break-all;
}
.workspace-icon {
  width: 40px;
  height: 40px;
  object-fit: cover;
  border-radius: 6px;
  display: block;
}
.workspace-icon-form {
  width: 64px;
  height: 64px;
  flex: none;
}
.icon-editor {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.hidden-file {
  display: none;
}
</style>
