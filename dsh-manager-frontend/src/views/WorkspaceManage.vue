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
import { checkCompat, type CompatCheckResult } from '@/api/compat'
import { useAuthStore } from '@/stores/auth'
import WorkspaceRolesPanel from '@/components/workspace/WorkspaceRolesPanel.vue'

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
interface CapabilityOption {
  value: string
  label: string
  /** 该条目要求的 dsh 版本区间（`*`/空=不限制），用于配置期兼容预检。 */
  dshVersionRange?: string
}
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
          dshVersionRange: (i as CatalogItem).dshVersionRange,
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

/** 默认图标的首字：标题优先，退回工作台码；与后端生成默认图标的口径一致。 */
function iconGlyph(label: string): string {
  const text = (label ?? '').trim()
  return text ? Array.from(text)[0] : '?'
}

/** 编辑弹窗里「未上传」时的预览字（跟随标题实时变化）。 */
const formIconGlyph = computed(() => iconGlyph(form.titleZh || form.workspaceCode))

function userLabel(sub: string): string {
  const hit = options.value.users.find((u) => u.sub === sub)
  return hit ? `${hit.username || sub}（${hit.displayName || hit.sub}）` : sub
}

/** 工作台角色下拉只展示当前工作台角色；历史数据找不到定义时原样显示编码。 */
function roleLabel(code: string): string {
  const hit = options.value.roles.find((r) => r.roleCode === code)
  return hit ? `${hit.roleName}（${code}）` : code
}

/**
 * 授权列只给「数量」，完整清单点开才看。
 *
 * 一个工作台常被授给几十上百个用户，全量平铺会把行撑成几十行、整张表都没法读。
 * 数量里包含历史遗留的全局角色行；它们不在列表里平铺，只在详情末尾提示一句，避免误以为是现役配置。
 */
const listCount = (items?: string[] | null) => (items ? items.length : 0)
const legacyRoleCodes = (row: WorkspaceItem) => [
  ...(row.manageRoles ?? []),
  ...(row.useRoles ?? []),
]

/** 按归属 profile 聚合的工作台数量（一个 profile 可挂多个工作台）。 */const profileGroups = computed(() => {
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
  /** 兼容字段：不展示、不提交全局角色，避免误选。 */
  manageRoles: string[]
  useRoles: string[]
  manageWorkspaceRoles: string[]
  useWorkspaceRoles: string[]
  manageUsers: string[]
  useUsers: string[]
  sortOrder: number
  status: number
  pluginIds: string[]
  skills: string[]
  /** 适用 dsh 版本区间（`*`/空 = 不限制）。 */
  dshVersionRange: string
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
    manageWorkspaceRoles: [],
    useWorkspaceRoles: [],
    manageUsers: [],
    useUsers: [],
    sortOrder: 0,
    status: 1,
    pluginIds: [],
    skills: [],
    dshVersionRange: '*',
  }
}

const form = reactive<WorkspaceForm>(emptyForm())

/**
 * 配置期兼容预检：把工作台的「适用 dsh 版本区间」与所选插件/技能各自要求的区间交给后端求交集。
 *
 * 冲突在保存前就展示出来，而不是等客户端 install 时被 dsh 的
 * `installation rejected: incompatible with dsh x.y.z` 挡下 —— 那时已经下发、成本更高。
 */
const compatResult = ref<CompatCheckResult | null>(null)
const compatChecking = ref(false)

function rangeOf(id: string, opts: Array<{ value: string; dshVersionRange?: string }>): string | undefined {
  return opts.find((o) => o.value === id)?.dshVersionRange
}

async function refreshCompat() {
  const items = [
    ...form.pluginIds.map((id) => ({
      name: displayCapability(id, pluginOptions.value),
      capType: 'PLUGIN',
      dshVersionRange: rangeOf(id, pluginOptions.value),
    })),
    ...form.skills.map((id) => ({
      name: displayCapability(id, skillOptions.value),
      capType: 'SKILL',
      dshVersionRange: rangeOf(id, skillOptions.value),
    })),
  ]
  compatChecking.value = true
  try {
    compatResult.value = await checkCompat({ dshVersionRange: form.dshVersionRange, items })
  } catch {
    // 预检是辅助信息，接口异常不阻塞编辑。
    compatResult.value = null
  } finally {
    compatChecking.value = false
  }
}

function resetForm() {
  Object.assign(form, emptyForm())
  editingId.value = null
  editingCanManage.value = false
  compatResult.value = null
}

/** 编辑弹窗的角色候选按目标工作台加载；新增时没有工作台，角色候选为空。 */
async function loadRoleOptions(workspaceId?: number) {
  const users = options.value.users
  try {
    options.value = await getWorkspaceOptions(workspaceId)
  } catch {
    options.value = { roles: [], users }
  }
}

function openCreate() {
  if (!canGrant.value) return
  resetForm()
  options.value.roles = []
  editingCanManage.value = true
  dialogVisible.value = true
}

async function openEdit(row: WorkspaceItem) {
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
    // 兼容字段回显但不展示：编辑时原样提交，避免误删历史全局角色授权。
    manageRoles: [...(row.manageRoles ?? [])],
    useRoles: [...(row.useRoles ?? [])],
    manageWorkspaceRoles: [...(row.manageWorkspaceRoles ?? [])],
    useWorkspaceRoles: [...(row.useWorkspaceRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useUsers: [...(row.useUsers ?? [])],
    sortOrder: row.sortOrder ?? 0,
    status: row.status ?? 1,
    // 已配置的 id 原样带入；目录里没有的历史 id 仍作为可删除的原始 tag 保留。
    pluginIds: [...(row.pluginIds ?? [])],
    skills: [...(row.skills ?? [])],
    dshVersionRange: row.dshVersionRange ?? '*',
  })
  dialogVisible.value = true
  await loadRoleOptions(row.id)
  void refreshCompat()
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
    manageWorkspaceRoles: clean(form.manageWorkspaceRoles),
    useWorkspaceRoles: clean(form.useWorkspaceRoles),
    manageUsers: clean(form.manageUsers),
    useUsers: clean(form.useUsers),
    pluginIds: clean(form.pluginIds),
    skills: clean(form.skills),
    // 空串统一成 *（后端也会归一化），避免出现「空区间」这种歧义值。
    dshVersionRange: form.dshVersionRange.trim() || '*',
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

// ===== 快速授权（表格行上的「授权」按钮，不用整条编辑） =====
/**
 * 只改四组授权，其它字段原样回传。
 *
 * 走的是同一个保存接口：工作台主体与授权行同事务重建，避免另开一个只改授权的口子
 * 导致资产引用行（插件 / 技能）与授权行的写入口径分叉。历史全局角色（manageRoles /
 * useRoles）不在这个弹窗里展示，但必须原样带上，否则顺手把老授权清空了。
 */
type GrantField = 'manageWorkspaceRoles' | 'useWorkspaceRoles' | 'manageUsers' | 'useUsers'
interface GrantOption { value: string; label: string }

const grantVisible = ref(false)
const grantSaving = ref(false)
const grantTarget = ref<WorkspaceItem | null>(null)
const grantRoleOptions = ref<GrantOption[]>([])
const grantUserOptions = ref<GrantOption[]>([])

function emptyGrants(): Record<GrantField, string[]> {
  return { manageWorkspaceRoles: [], useWorkspaceRoles: [], manageUsers: [], useUsers: [] }
}
const grantForm = reactive<Record<GrantField, string[]>>(emptyGrants())

/** 四组授权共用一套渲染配置，与管理/编辑弹窗的字段一一对应。 */
const grantFields = computed(() => [
  {
    key: 'manageWorkspaceRoles' as GrantField,
    label: '管理 · 角色',
    options: grantRoleOptions.value,
    placeholder: '只列该工作台角色；命中即可管理（隐含使用）',
  },
  {
    key: 'manageUsers' as GrantField,
    label: '管理 · 用户',
    options: grantUserOptions.value,
    placeholder: '可批量选择；用户 sub 命中即可管理（隐含使用）',
  },
  {
    key: 'useWorkspaceRoles' as GrantField,
    label: '使用 · 角色',
    options: grantRoleOptions.value,
    placeholder: '只列该工作台角色；命中即可使用，不可管理',
  },
  {
    key: 'useUsers' as GrantField,
    label: '使用 · 用户',
    options: grantUserOptions.value,
    placeholder: '可批量选择；仅可使用，管控端只读',
  },
])

/** 已授但候选里没有的值（角色被删、历史残留）也要能显示，否则等于看不见历史授权。 */
function mergeOptions(options: GrantOption[], current: string[]): GrantOption[] {
  const known = new Set(options.map((o) => o.value))
  const extra = Array.from(new Set(current.filter((code) => code && !known.has(code)))).map((code) => ({
    value: code,
    label: `${code}（历史）`,
  }))
  return options.concat(extra)
}

async function openGrants(row: WorkspaceItem) {
  if (!row.canManage) return
  grantTarget.value = row
  Object.assign(grantForm, {
    manageWorkspaceRoles: [...(row.manageWorkspaceRoles ?? [])],
    useWorkspaceRoles: [...(row.useWorkspaceRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useUsers: [...(row.useUsers ?? [])],
  })
  grantVisible.value = true
  // 角色候选按目标工作台加载：工作台角色只归属一个工作台，不能拿全局角色顶替。
  try {
    const opt = await getWorkspaceOptions(row.id)
    grantRoleOptions.value = mergeOptions(
      opt.roles.map((r) => ({ value: r.roleCode, label: `${r.roleName}（${r.roleCode}）` })),
      [...grantForm.manageWorkspaceRoles, ...grantForm.useWorkspaceRoles]
    )
    grantUserOptions.value = mergeOptions(
      opt.users.map((u) => ({ value: u.sub, label: `${u.username || u.sub}（${u.displayName || u.sub}）` })),
      [...grantForm.manageUsers, ...grantForm.useUsers]
    )
  } catch {
    /* 拦截器已提示；候选加载失败时仍保留历史值可选 */
    const users = options.value.users.map((u) => ({
      value: u.sub,
      label: `${u.username || u.sub}（${u.displayName || u.sub}）`,
    }))
    grantUserOptions.value = mergeOptions(users, [...grantForm.manageUsers, ...grantForm.useUsers])
  }
}

async function submitGrants() {
  const row = grantTarget.value
  if (!row) return
  const clean = (values: string[]) => values.map((v) => v.trim()).filter(Boolean)
  grantSaving.value = true
  try {
    await updateWorkspace({
      id: row.id,
      workspaceCode: row.workspaceCode,
      profileCode: row.profileCode,
      titleZh: row.titleZh,
      titleEn: row.titleEn,
      descZh: row.descZh ?? '',
      descEn: row.descEn ?? '',
      iconBase64: row.iconBase64 ?? '',
      // 历史全局角色原样保留：这个弹窗不展示它们，也不该顺手删掉
      manageRoles: [...(row.manageRoles ?? [])],
      useRoles: [...(row.useRoles ?? [])],
      manageWorkspaceRoles: clean(grantForm.manageWorkspaceRoles),
      useWorkspaceRoles: clean(grantForm.useWorkspaceRoles),
      manageUsers: clean(grantForm.manageUsers),
      useUsers: clean(grantForm.useUsers),
      pluginIds: [...(row.pluginIds ?? [])],
      skills: [...(row.skills ?? [])],
      sortOrder: row.sortOrder ?? 0,
      status: row.status ?? 1,
      canManage: true,
      canUse: true,
    })
    ElMessage.success('授权已保存')
    grantVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    grantSaving.value = false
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
  void loadRoleOptions()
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
        授权全空的工作台，普通用户在客户端与管控端都看不到；全局
        <code>workspace:manage</code> 管理员可见可管全部。
        角色请在下方「工作台角色与成员」中为当前工作台创建，编辑弹窗只展示该工作台角色。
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
            <span v-else class="workspace-icon icon-fallback" :title="`未上传图标，默认显示首字：${iconGlyph(row.titleZh || row.workspaceCode)}`">
              {{ iconGlyph(row.titleZh || row.workspaceCode) }}
            </span>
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
        <el-table-column label="授权" min-width="235">
          <template #default="{ row }">
            <div class="grant-cell">
            <el-popover placement="top-start" :width="440" trigger="click">
              <template #reference>
                <div class="grant-summary">
                  <div class="id-line">
                    管理：{{ listCount(row.manageWorkspaceRoles) }} 角色 ·
                    {{ listCount(row.manageUsers) }} 用户
                  </div>
                  <div class="id-line">
                    使用：{{ listCount(row.useWorkspaceRoles) }} 角色 ·
                    {{ listCount(row.useUsers) }} 用户
                  </div>
                  <span class="grant-more">查看全部</span>
                </div>
              </template>
              <div class="grant-detail">
                <div
                  v-for="group in [
                    { title: '管理角色', type: 'warning', codes: row.manageWorkspaceRoles },
                    { title: '使用角色', type: 'info', codes: row.useWorkspaceRoles },
                  ]"
                  :key="`gr-${group.title}`"
                  class="grant-group"
                >
                  <div class="grant-group-title">{{ group.title }}（{{ listCount(group.codes) }}）</div>
                  <div class="grant-tags">
                    <el-tag
                      v-for="code in group.codes || []"
                      :key="`${group.title}-${code}`"
                      size="small"
                      :type="group.type"
                      >{{ roleLabel(code) }}</el-tag
                    >
                    <span v-if="!listCount(group.codes)" class="sub-text">—</span>
                  </div>
                </div>
                <div
                  v-for="group in [
                    { title: '管理用户', users: row.manageUsers },
                    { title: '使用用户', users: row.useUsers },
                  ]"
                  :key="`gu-${group.title}`"
                  class="grant-group"
                >
                  <div class="grant-group-title">{{ group.title }}（{{ listCount(group.users) }}）</div>
                  <div class="grant-tags">
                    <el-tag
                      v-for="sub in group.users || []"
                      :key="`${group.title}-${sub}`"
                      size="small"
                      effect="plain"
                      >{{ userLabel(sub) }}</el-tag
                    >
                    <span v-if="!listCount(group.users)" class="sub-text">—</span>
                  </div>
                </div>
                <div v-if="legacyRoleCodes(row).length" class="grant-group">
                  <div class="grant-group-title">全局角色授权（历史）</div>
                  <div class="id-line">
                    {{ legacyRoleCodes(row).join('、') }}（编辑保存时原样保留，不需要可到「角色管理」清理）
                  </div>
                </div>
              </div>
            </el-popover>
            <!-- 快速授权：只改四组授权，不用整条编辑 -->
            <div class="grant-act">
              <el-button
                v-if="row.canManage"
                link
                type="primary"
                size="small"
                @click="openGrants(row)"
                >授权</el-button
              >
              <el-tooltip v-else content="只有该工作台管理员可以修改授权" placement="top">
                <span class="sub-text">授权</span>
              </el-tooltip>
            </div>
            </div>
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
        <el-table-column label="dsh 版本" min-width="160">
          <template #default="{ row }">
            <code class="id-line">{{ row.dshVersionRange || '*' }}</code>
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

    <WorkspaceRolesPanel
      :workspaces="list"
      :users="options.users"
      @changed="load"
    />

    <el-dialog
      v-model="dialogVisible"
      :title="editingId != null ? '编辑工作台' : '新增工作台'"
      width="760px"
    >
      <el-form label-width="120px">
        <el-form-item label="工作台图标">
          <div class="icon-editor">
            <img v-if="form.iconBase64" :src="`data:image/png;base64,${form.iconBase64}`" class="workspace-icon workspace-icon-form" alt="图标预览" />
            <span v-else class="workspace-icon workspace-icon-form icon-fallback" title="未上传时自动用首字生成默认图标">
              {{ formIconGlyph }}
            </span>
            <input ref="iconInput" type="file" accept="image/*" class="hidden-file" @change="onIconChange" />
            <el-button size="small" :loading="iconUploading" @click="iconInput?.click()">
              上传图片
            </el-button>
            <el-button v-if="form.iconBase64" size="small" @click="form.iconBase64 = ''">清除</el-button>
            <span class="hint">
              任意图片，服务端统一裁为 64×64 PNG；不上传（或点清除后保存）会自动用标题首字生成默认图标。
            </span>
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
        <el-form-item label="管理工作台角色">
          <el-select
            v-model="form.manageWorkspaceRoles"
            multiple
            filterable
            style="width: 100%"
            placeholder="只展示当前工作台角色；命中即可管理"
          >
            <el-option
              v-for="role in options.roles"
              :key="role.id"
              :label="`${role.roleName}（${role.roleCode}）`"
              :value="role.roleCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="使用工作台角色">
          <el-select
            v-model="form.useWorkspaceRoles"
            multiple
            filterable
            style="width: 100%"
            placeholder="只展示当前工作台角色；命中即可使用但不可管理"
          >
            <el-option
              v-for="role in options.roles"
              :key="role.id"
              :label="`${role.roleName}（${role.roleCode}）`"
              :value="role.roleCode"
            />
          </el-select>
          <div class="hint">
            角色在下方「工作台角色与成员」中维护；新增工作台请先保存，再创建角色后回来选择。
          </div>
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
            @change="refreshCompat"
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
            @change="refreshCompat"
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
        <el-form-item label="适用 dsh 版本">
          <el-input
            v-model="form.dshVersionRange"
            style="width: 320px"
            placeholder="如 >=0.2.2-rc.5 <0.3.0；* 表示不限制"
            @change="refreshCompat"
          />
          <div class="hint">
            该工作台适用的 dsh 运行时区间，写法同 npm semver：<code>&gt;=0.2.2-rc.5 &lt;0.3.0</code>、
            <code>^0.2.0</code>、<code>0.2.2-rc.5</code>。<code>*</code> 表示不限版本。
            保存时与所选插件/技能各自要求的区间求交集，冲突当场提示，不必等客户端安装失败。
          </div>
          <el-alert
            v-if="compatResult && !compatResult.compatible"
            class="compat-alert"
            type="error"
            :closable="false"
            show-icon
            title="存在版本冲突"
          >
            <div v-for="c in compatResult.conflicts" :key="c.name">{{ c.reason }}</div>
          </el-alert>
          <el-alert
            v-else-if="compatResult && compatResult.notices.length"
            class="compat-alert"
            type="info"
            :closable="false"
            show-icon
            :title="compatResult.notices.join('；')"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" />
          <div class="hint">数字越小越靠前</div>
        </el-form-item>        <el-form-item label="状态">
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

    <el-dialog v-model="grantVisible" title="工作台授权" width="620px">
      <div class="hint" style="margin-bottom: 12px">
        {{ grantTarget?.titleZh }}（{{ grantTarget?.workspaceCode }}）· 归属 Profile
        {{ grantTarget?.profileCode }}
      </div>
      <el-form label-width="110px">
        <el-form-item v-for="f in grantFields" :key="`g-${f.key}`" :label="f.label">
          <el-select
            v-model="grantForm[f.key]"
            multiple
            filterable
            clearable
            style="width: 100%"
            :placeholder="f.placeholder"
          >
            <el-option v-for="opt in f.options" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div class="hint">
        管理授权隐含使用；某一组留空即「不额外授权」。角色只列该工作台自己的角色（在下方「工作台角色与成员」里维护），
        不用全局角色顶替。历史全局角色授权不在本弹窗展示，保存时原样保留。
        四组都空的工作台，普通用户在客户端和管控端都看不到。
      </div>
      <template #footer>
        <el-button @click="grantVisible = false">取消</el-button>
        <el-button type="primary" :loading="grantSaving" @click="submitGrants">保存授权</el-button>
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

/* 兼容预检结果紧贴输入框，不另起一段间距 */
.compat-alert {
  margin-top: 8px;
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
/* 授权列：摘要 + 「授权」按钮，点摘要看完整清单 */
.grant-cell {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}
.grant-act {
  flex: none;
}
.grant-summary {
  cursor: pointer;
  user-select: none;
}
.grant-summary :deep(.id-line) {
  font-variant-numeric: tabular-nums;
}
.grant-more {
  color: var(--el-color-primary);
  font-size: 12px;
}
.grant-detail {
  max-height: 360px;
  overflow-y: auto;
}
.grant-group {
  padding: 6px 0;
  border-bottom: 1px dashed #ebeef5;
}
.grant-group:last-child {
  border-bottom: none;
}
.grant-group-title {
  margin-bottom: 6px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.grant-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.workspace-icon {
  width: 40px;
  height: 40px;
  object-fit: cover;
  border-radius: 6px;
  display: block;
}
/* 未上传时的默认图标占位：与后端生成的首字图视觉一致 */
.icon-fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #6b8cff, #4a6cf7);
  color: #fff;
  font-size: 18px;
  font-weight: 600;
  line-height: 1;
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
