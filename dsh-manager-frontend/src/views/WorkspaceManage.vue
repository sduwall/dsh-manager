<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createWorkspace,
  deleteWorkspace,
  listWorkspaces,
  updateWorkspace,
  type WorkspaceItem,
} from '@/api/workspace'
import { listPlugins, type CatalogItem } from '@/api/plugin'

const loading = ref(false)
const list = ref<WorkspaceItem[]>([])

/**
 * 能力目录可选项：只取配置了「工作台引用 id」的条目。
 * PLUGIN 条目的 entryId 是 cordis entry id，SKILL 条目的 entryId 是技能目录名——
 * 它们才是 workspace.pluginIds / skills 需要的标识，绝不能用 capCode 顶替。
 * 目录条目无 entryId 时不进候选，避免误禁工作台插件。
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
function displayCapability(id: string, options: CapabilityOption[]): string {
  const hit = options.find((o) => o.value === id)
  return hit ? hit.label : id
}

/**
 * 按归属 profile 聚合的工作台数量。
 *
 * 一个 profile 下可挂**多个**工作台（共享其依赖），客户端同一时刻只启用一个。
 * 把这个 N:1 形态显式统计出来，避免维护者误以为「工作台 = profile」。
 */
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
const form = reactive({
  workspaceCode: '',
  profileCode: '',
  titleZh: '',
  titleEn: '',
  descZh: '',
  descEn: '',
  sortOrder: 0,
  status: 1,
  pluginIds: [] as string[],
  skills: [] as string[],
})

function resetForm() {
  form.workspaceCode = ''
  form.profileCode = ''
  form.titleZh = ''
  form.titleEn = ''
  form.descZh = ''
  form.descEn = ''
  form.sortOrder = 0
  form.status = 1
  form.pluginIds = []
  form.skills = []
  editingId.value = null
}

function openCreate() {
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: WorkspaceItem) {
  resetForm()
  editingId.value = row.id
  form.workspaceCode = row.workspaceCode
  form.profileCode = row.profileCode
  form.titleZh = row.titleZh
  form.titleEn = row.titleEn
  form.descZh = row.descZh ?? ''
  form.descEn = row.descEn ?? ''
  form.sortOrder = row.sortOrder ?? 0
  form.status = row.status ?? 1
  // 编辑回显：已配置的 id 原样带入；el-select 会按 option.value 匹配显示名称，
  // 目录里没有的历史 id 仍作为可删除的原始 tag 保留，避免用户配置丢失。
  form.pluginIds = row.pluginIds?.length ? [...row.pluginIds] : []
  form.skills = row.skills?.length ? [...row.skills] : []
  dialogVisible.value = true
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
  const pluginIds = form.pluginIds.map((v) => v.trim()).filter(Boolean)
  const skills = form.skills.map((v) => v.trim()).filter(Boolean)
  const base = {
    workspaceCode: form.workspaceCode.trim(),
    profileCode: form.profileCode.trim(),
    titleZh: form.titleZh.trim(),
    titleEn: form.titleEn.trim(),
    descZh: form.descZh.trim(),
    descEn: form.descEn.trim(),
    pluginIds,
    skills,
    sortOrder: form.sortOrder,
    status: form.status,
  }
  try {
    if (editingId.value != null) {
      await updateWorkspace({ id: editingId.value, ...base })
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
})
</script>

<template>
  <div>
    <el-card class="page-card">
      <template #header>
        <div class="workspace-manage-head">
          <span>工作台目录（{{ list.length }}）</span>
          <el-button type="primary" size="small" @click="openCreate">新增工作台</el-button>
        </div>
      </template>
      <div class="hint" style="margin-bottom: 10px">
        工作台是比 profile 更轻量的场景身份：<b>共享</b>归属 profile 的依赖（不重复安装），
        但启用插件、技能与会话存储相互隔离。同一个 profile 下可挂多个工作台，
        客户端同一时刻只启用其中一个（切换时会连带切 profile，需用户确认）。
        仅「上架」的工作台会被客户端拉取；修改后客户端重新拉取即可生效（无需发版）。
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
        <el-table-column prop="workspaceCode" label="工作台码" min-width="140" />
        <el-table-column label="标题（中 / 英）" min-width="200">
          <template #default="{ row }">
            <div>{{ row.titleZh }}</div>
            <div class="sub-text">{{ row.titleEn }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="profileCode" label="归属 Profile" min-width="130" />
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
            <el-button link type="primary" @click="toggleStatus(row)">
              {{ row.status === 1 ? '下架' : '上架' }}
            </el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId != null ? '编辑工作台' : '新增工作台'"
      width="680px"
    >
      <el-form label-width="110px">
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
        <el-button type="primary" @click="submit">保存</el-button>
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
.row-editor {
  width: 100%;
}
.row-editor-line {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}
</style>
