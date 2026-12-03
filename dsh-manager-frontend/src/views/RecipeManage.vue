<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createRecipe,
  deleteRecipe,
  listRecipeOptions,
  listRecipes,
  updateRecipe,
  type RecipeItem,
} from '@/api/recipe'
import { listPlugins, type CatalogItem } from '@/api/plugin'
import { checkCompat, type CompatCheckResult } from '@/api/compat'

const loading = ref(false)
const list = ref<RecipeItem[]>([])

/** 表格里每组最多直出几条规格，其余折叠进「还有 N 个」浮层，避免上百条把行撑爆。 */
const ASSET_PREVIEW = 3

/**
 * 平台已有插件、技能各自一组下拉选项。
 *
 * <p>配方里插件与技能分开填：选中后把安装规格（没有安装规格时退回能力码）
 * 写进对应的列表，后端按 cap_type + install_spec/cap_code/entry_id 落成引用行，
 * 保存时新增、编辑时删掉即解除，不需要额外的关联表。
 */
interface AssetOption {
  value: string
  label: string
  /** 该插件/技能要求的 dsh 版本区间（`*`/空=不限制），配置期预检用。 */
  dshVersionRange?: string
}
const pluginOptions = ref<AssetOption[]>([])
const skillOptions = ref<AssetOption[]>([])

function toOption(item: CatalogItem, tag: string): AssetOption {
  const spec = (item.installSpec ?? '').trim()
  const value = spec || item.capCode
  const name = item.name?.trim() || item.capCode
  return {
    value,
    label: spec ? `${name} · ${spec}` : `${tag} ${name} · ${item.capCode}（无安装规格，仅建引用）`,
    dshVersionRange: item.dshVersionRange,
  }
}

async function loadAssets() {
  try {
    const [plugins, skills] = await Promise.all([
      listPlugins(undefined, undefined, 'PLUGIN'),
      listPlugins(undefined, undefined, 'SKILL'),
    ])
    pluginOptions.value = plugins.map((p) => toOption(p, '插件'))
    skillOptions.value = skills.map((s) => toOption(s, '技能'))
  } catch {
    /* 拦截器已提示；下拉为空时仍可手输 */
    pluginOptions.value = []
    skillOptions.value = []
  }
}

async function load() {
  loading.value = true
  try {
    list.value = await listRecipes()
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

// ===== 授权（谁能管理 / 谁能使用） =====
/**
 * 配方授权候选：全局角色 + 全局用户。
 *
 * <p>只有全局角色，不像工作台还有「本地角色」——配方目录是平台级的，没有再套一层角色体系。
 * 授权只影响「管控端能不能维护这条配方」和「客户端配方广场能不能看到」，与包本身无关。
 */
interface GrantOption {
  value: string
  label: string
}
const roleOptions = ref<GrantOption[]>([])
const userOptions = ref<GrantOption[]>([])

async function loadGrantOptions() {
  try {
    const options = await listRecipeOptions()
    roleOptions.value = (options.roles ?? []).map((r) => ({
      value: r.roleCode,
      label: `${r.roleName || r.roleCode}（${r.roleCode}）`,
    }))
    userOptions.value = (options.users ?? []).map((u) => ({
      value: u.sub,
      label: `${u.displayName || u.username || u.sub}（${u.sub}）`,
    }))
  } catch {
    roleOptions.value = []
    userOptions.value = []
  }
}

type GrantField = 'manageRoles' | 'manageUsers' | 'useRoles' | 'useUsers'

/** 四个授权维度共用一套渲染配置，新增/编辑弹窗与快速授权弹窗都按它铺表单。 */
const grantFields = computed(() => [
  { key: 'manageRoles' as GrantField, label: '管理 · 角色', options: roleOptions.value, placeholder: '可选：可维护该配方的角色' },
  { key: 'manageUsers' as GrantField, label: '管理 · 用户', options: userOptions.value, placeholder: '可选：可维护该配方的用户' },
  { key: 'useRoles' as GrantField, label: '使用 · 角色', options: roleOptions.value, placeholder: '可选：可使用该配方的角色' },
  { key: 'useUsers' as GrantField, label: '使用 · 用户', options: userOptions.value, placeholder: '可选：可使用该配方的用户' },
])

function emptyGrants(): Record<GrantField, string[]> {
  return { manageRoles: [], manageUsers: [], useRoles: [], useUsers: [] }
}

function grantCounts(row: RecipeItem) {
  return {
    manage: (row.manageRoles ?? []).length + (row.manageUsers ?? []).length,
    use: (row.useRoles ?? []).length + (row.useUsers ?? []).length,
  }
}

const listCount = (items?: string[] | null) => (items ? items.length : 0)

/** 显式授权主体编码转展示名；候选里没有的历史值原样显示并标注，避免看起来像丢数据。 */
function roleLabel(code: string): string {
  const hit = roleOptions.value.find((o) => o.value === code)
  return hit ? hit.label : `${code}（历史）`
}
function userLabel(sub: string): string {
  const hit = userOptions.value.find((o) => o.value === sub)
  return hit ? hit.label : `${sub}（历史）`
}

/** 把行数据还原成提交体（不把 canManage / canUse 这些只读字段回传）。 */
function toPayload(row: RecipeItem) {
  return {
    id: row.id,
    recipeCode: row.recipeCode,
    titleZh: row.titleZh,
    titleEn: row.titleEn,
    descZh: row.descZh ?? '',
    descEn: row.descEn ?? '',
    suggestedProfile: row.suggestedProfile,
    plugins: [...(row.plugins ?? [])],
    skills: [...(row.skills ?? [])],
    // 上下架等只改部分字段时也要带上，否则会被后端归一成默认 *，把运营填的区间冲掉。
    dshVersionRange: row.dshVersionRange ?? '*',
    sortOrder: row.sortOrder ?? 0,
    status: row.status,
    manageRoles: [...(row.manageRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useRoles: [...(row.useRoles ?? [])],
    useUsers: [...(row.useUsers ?? [])],
  }
}

// ===== 新增 / 编辑 =====
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  recipeCode: '',
  titleZh: '',
  titleEn: '',
  descZh: '',
  descEn: '',
  suggestedProfile: '',
  sortOrder: 0,
  status: 1,
  plugins: [] as string[],
  skills: [] as string[],
  /** 适用 dsh 版本区间（`*`/空 = 不限制）。 */
  dshVersionRange: '*',
  ...emptyGrants(),
})

/**
 * 配置期兼容预检：配方声明的适用区间 × 所列插件/技能各自要求的区间。
 *
 * 冲突在保存前就展示出来，避免等客户端 install 时才发现
 * `installation rejected: incompatible with dsh x.y.z`（那时已经下发，代价更高）。
 */
const compatResult = ref<CompatCheckResult | null>(null)

function rangeOf(spec: string, opts: AssetOption[]): string | undefined {
  return opts.find((o) => o.value === spec)?.dshVersionRange
}

async function refreshCompat() {
  const items = [
    ...form.plugins.map((spec) => ({
      name: spec,
      capType: 'PLUGIN',
      dshVersionRange: rangeOf(spec, pluginOptions.value),
    })),
    ...form.skills.map((spec) => ({
      name: spec,
      capType: 'SKILL',
      dshVersionRange: rangeOf(spec, skillOptions.value),
    })),
  ]
  try {
    compatResult.value = await checkCompat({ dshVersionRange: form.dshVersionRange, items })
  } catch {
    // 预检是辅助信息，接口异常不阻塞编辑。
    compatResult.value = null
  }
}

function resetForm() {
  form.recipeCode = ''
  form.titleZh = ''
  form.titleEn = ''
  form.descZh = ''
  form.descEn = ''
  form.suggestedProfile = ''
  form.sortOrder = 0
  form.status = 1
  form.plugins = []
  form.skills = []
  form.dshVersionRange = '*'
  Object.assign(form, emptyGrants())
  editingId.value = null
  compatResult.value = null
}

function openCreate() {
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: RecipeItem) {
  resetForm()
  editingId.value = row.id
  form.recipeCode = row.recipeCode
  form.titleZh = row.titleZh
  form.titleEn = row.titleEn
  form.descZh = row.descZh ?? ''
  form.descEn = row.descEn ?? ''
  form.suggestedProfile = row.suggestedProfile
  form.sortOrder = row.sortOrder ?? 0
  form.status = row.status ?? 1
  form.plugins = [...(row.plugins ?? [])]
  form.skills = [...(row.skills ?? [])]
  form.dshVersionRange = row.dshVersionRange ?? '*'
  Object.assign(form, {
    manageRoles: [...(row.manageRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useRoles: [...(row.useRoles ?? [])],
    useUsers: [...(row.useUsers ?? [])],
  })
  dialogVisible.value = true
  void refreshCompat()
}

// ===== 快速授权弹窗（表格行上的「授权」按钮） =====
const grantVisible = ref(false)
const grantTarget = ref<RecipeItem | null>(null)
const grantEditing = reactive(emptyGrants())

function openGrants(row: RecipeItem) {
  grantTarget.value = row
  Object.assign(grantEditing, {
    manageRoles: [...(row.manageRoles ?? [])],
    manageUsers: [...(row.manageUsers ?? [])],
    useRoles: [...(row.useRoles ?? [])],
    useUsers: [...(row.useUsers ?? [])],
  })
  grantVisible.value = true
}

async function submitGrants() {
  const row = grantTarget.value
  if (!row) {
    return
  }
  try {
    await updateRecipe({ ...toPayload(row), ...grantEditing })
    ElMessage.success('授权已保存')
    grantVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function submit() {
  if (!form.recipeCode.trim() || !form.titleZh.trim() || !form.titleEn.trim() || !form.suggestedProfile.trim()) {
    ElMessage.warning('配方唯一码、中英标题与建议 Profile 均为必填')
    return
  }
  const plugins = form.plugins.map((b) => b.trim()).filter(Boolean)
  const skills = form.skills.map((b) => b.trim()).filter(Boolean)
  if (!plugins.length && !skills.length) {
    ElMessage.warning('至少填一个插件或技能')
    return
  }
  const base = {
    recipeCode: form.recipeCode.trim(),
    titleZh: form.titleZh.trim(),
    titleEn: form.titleEn.trim(),
    descZh: form.descZh.trim(),
    descEn: form.descEn.trim(),
    suggestedProfile: form.suggestedProfile.trim(),
    plugins,
    skills,
    // 空串统一成 *（后端也会归一化），避免「空区间」这种歧义值。
    dshVersionRange: form.dshVersionRange.trim() || '*',
    sortOrder: form.sortOrder,
    status: form.status,
    manageRoles: [...form.manageRoles],
    manageUsers: [...form.manageUsers],
    useRoles: [...form.useRoles],
    useUsers: [...form.useUsers],
  }
  try {
    if (editingId.value != null) {
      await updateRecipe({ id: editingId.value, ...base })
      ElMessage.success('更新成功')
    } else {
      await createRecipe(base)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function toggleStatus(row: RecipeItem) {
  const next = row.status === 1 ? 0 : 1
  try {
    await updateRecipe({ ...toPayload(row), status: next })
    ElMessage.success(next === 1 ? '已上架' : '已下架')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function onDelete(row: RecipeItem) {
  try {
    await ElMessageBox.confirm(`确认删除配方「${row.titleZh}」（${row.recipeCode}）？`, '提示', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteRecipe(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  void load()
  void loadAssets()
  void loadGrantOptions()
})
</script>

<template>
  <div>
    <el-card class="page-card">
      <template #header>
        <div class="recipe-manage-head">
          <span>配方广场目录（{{ list.length }}）</span>
          <el-button type="primary" size="small" @click="openCreate">新增配方</el-button>
        </div>
      </template>
      <div class="hint" style="margin-bottom: 10px">
        配方是客户端「配方广场」展示的预配置 profile 模板：建议 Profile 名 + 一组插件 + 一组技能。
        仅「上架」的配方会被客户端拉取；修改后客户端重新打开配方广场即可生效（无需发版）。
        <br />
        授权：<b>管理</b>可维护该配方（含编辑、上下架、删除），<b>使用</b>只决定客户端能否看到并用它安装。
        若某人已有该配方「建议 Profile」下任一工作台的管理 / 使用权限，默认继承对应的管理 / 使用权，不必在此重复授。
        列表只显示你能管理或能使用的配方，只授权了使用权的人在此页为只读。
      </div>
      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="recipeCode" label="配方码" min-width="140" />
        <el-table-column label="标题（中 / 英）" min-width="220">
          <template #default="{ row }">
            <div>{{ row.titleZh }}</div>
            <div class="sub-text">{{ row.titleEn }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="suggestedProfile" label="建议 Profile" min-width="140" />
        <el-table-column label="包含插件 / 技能" min-width="260">
          <template #default="{ row }">
            <div v-if="(row.plugins || []).length" class="asset-group">
              <span class="asset-tag">插件 {{ row.plugins.length }}</span>
              <div v-for="b in row.plugins.slice(0, ASSET_PREVIEW)" :key="`p-${b}`" class="bundle-line">{{ b }}</div>
              <el-popover v-if="row.plugins.length > ASSET_PREVIEW" placement="top" :width="360" trigger="click">
                <template #reference>
                  <span class="asset-more">还有 {{ row.plugins.length - ASSET_PREVIEW }} 个</span>
                </template>
                <div class="asset-pop">
                  <div v-for="b in row.plugins" :key="`pt-${b}`" class="bundle-line">{{ b }}</div>
                </div>
              </el-popover>
            </div>
            <div v-if="(row.skills || []).length" class="asset-group">
              <span class="asset-tag asset-tag-skill">技能 {{ row.skills.length }}</span>
              <div v-for="b in row.skills.slice(0, ASSET_PREVIEW)" :key="`s-${b}`" class="bundle-line">{{ b }}</div>
              <el-popover v-if="row.skills.length > ASSET_PREVIEW" placement="top" :width="360" trigger="click">
                <template #reference>
                  <span class="asset-more">还有 {{ row.skills.length - ASSET_PREVIEW }} 个</span>
                </template>
                <div class="asset-pop">
                  <div v-for="b in row.skills" :key="`st-${b}`" class="bundle-line">{{ b }}</div>
                </div>
              </el-popover>
            </div>
            <span v-if="!(row.plugins || []).length && !(row.skills || []).length" class="sub-text">—</span>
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
        <el-table-column label="授权（管理 / 使用）" width="205">
          <template #default="{ row }">
            <div class="grant-counts">
              <!-- 点「管理」看管理档明细，点「使用」看使用档明细 -->
              <el-popover placement="bottom-start" :width="400" trigger="click">
                <template #reference>
                  <span class="grant-badge grant-badge-click">管理 {{ grantCounts(row).manage }}</span>
                </template>
                <div class="grant-detail">
                  <div class="grant-group">
                    <div class="grant-group-title">管理角色（{{ listCount(row.manageRoles) }}）</div>
                    <div class="grant-tags">
                      <el-tag
                        v-for="code in row.manageRoles || []"
                        :key="`mr-${code}`"
                        size="small"
                        type="warning"
                        >{{ roleLabel(code) }}</el-tag
                      >
                      <span v-if="!listCount(row.manageRoles)" class="sub-text">—</span>
                    </div>
                  </div>
                  <div class="grant-group">
                    <div class="grant-group-title">管理用户（{{ listCount(row.manageUsers) }}）</div>
                    <div class="grant-tags">
                      <el-tag
                        v-for="sub in row.manageUsers || []"
                        :key="`mu-${sub}`"
                        size="small"
                        type="warning"
                        effect="plain"
                        >{{ userLabel(sub) }}</el-tag
                      >
                      <span v-if="!listCount(row.manageUsers)" class="sub-text">—</span>
                    </div>
                  </div>
                  <div class="grant-note">
                    计数只算显式授权行；建议 Profile「{{ row.suggestedProfile }}」下工作台有管理权的人会自动继承该配方的管理权，
                    所以计数为 0 也可能可管。
                  </div>
                </div>
              </el-popover>
              <el-popover placement="bottom-start" :width="400" trigger="click">
                <template #reference>
                  <span class="grant-badge grant-badge-use grant-badge-click">使用 {{ grantCounts(row).use }}</span>
                </template>
                <div class="grant-detail">
                  <div class="grant-group">
                    <div class="grant-group-title">使用角色（{{ listCount(row.useRoles) }}）</div>
                    <div class="grant-tags">
                      <el-tag
                        v-for="code in row.useRoles || []"
                        :key="`ur-${code}`"
                        size="small"
                        type="info"
                        >{{ roleLabel(code) }}</el-tag
                      >
                      <span v-if="!listCount(row.useRoles)" class="sub-text">—</span>
                    </div>
                  </div>
                  <div class="grant-group">
                    <div class="grant-group-title">使用用户（{{ listCount(row.useUsers) }}）</div>
                    <div class="grant-tags">
                      <el-tag
                        v-for="sub in row.useUsers || []"
                        :key="`uu-${sub}`"
                        size="small"
                        type="info"
                        effect="plain"
                        >{{ userLabel(sub) }}</el-tag
                      >
                      <span v-if="!listCount(row.useUsers)" class="sub-text">—</span>
                    </div>
                  </div>
                  <div class="grant-note">
                    计数只算显式授权行；建议 Profile「{{ row.suggestedProfile }}」下工作台的使用权也会继承成该配方的使用权。
                    继承单向：这里的配方使用授权不会反过来放开工作台权限。
                  </div>
                </div>
              </el-popover>
            </div>
            <el-button
              link
              type="primary"
              :disabled="!row.canManage"
              @click="openGrants(row)"
            >
              授权
            </el-button>
            <el-tooltip v-if="row.canManage === false" content="你只有该配方的使用权，不能修改授权" placement="top">
              <el-tag size="small" type="warning" effect="plain">只读</el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!row.canManage" @click="toggleStatus(row)">
              {{ row.status === 1 ? '下架' : '上架' }}
            </el-button>
            <el-button link type="primary" :disabled="!row.canManage" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" :disabled="!row.canManage" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editingId != null ? '编辑配方' : '新增配方'" width="640px">
      <el-form label-width="110px">
        <el-form-item label="配方码" required>
          <el-input v-model="form.recipeCode" placeholder="如 web-workbench，唯一" :disabled="editingId != null" />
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
        <el-form-item label="建议 Profile" required>
          <el-input v-model="form.suggestedProfile" placeholder="如 wall-web，导入时用户可改" />
        </el-form-item>
        <el-form-item label="插件">
          <el-select
            v-model="form.plugins"
            multiple
            filterable
            allow-create
            default-first-option
            reserve-keyword
            collapse-tags
            collapse-tags-tooltip
            style="width: 100%"
            placeholder="从平台插件里选，或直接手输 pnpm 规格后回车"
            @change="refreshCompat"
          >
            <el-option v-for="opt in pluginOptions" :key="`p-${opt.value}`" :label="opt.label" :value="opt.value" />
          </el-select>
          <div class="hint">
            只列平台「插件」目录里的条目；选中会把安装规格（没有则用能力码）填进来，
            保存后自动建立引用，编辑时删掉即解除。手输规格同样可用，但与目录对不上时只当手工包。
          </div>
        </el-form-item>
        <el-form-item label="技能">
          <el-select
            v-model="form.skills"
            multiple
            filterable
            allow-create
            default-first-option
            reserve-keyword
            collapse-tags
            collapse-tags-tooltip
            style="width: 100%"
            placeholder="从平台技能里选，或直接手输 pnpm 规格后回车"
            @change="refreshCompat"
          >
            <el-option v-for="opt in skillOptions" :key="`s-${opt.value}`" :label="opt.label" :value="opt.value" />
          </el-select>
          <div class="hint">
            只列平台「技能」目录里的条目；与插件分开落库，引用检查时按技能单独匹配。
          </div>
        </el-form-item>
        <el-form-item label="适用 dsh 版本">
          <el-input
            v-model="form.dshVersionRange"
            style="width: 320px"
            placeholder="如 >=0.2.0-rc.2 <0.2.1；* 表示不限制"
            @change="refreshCompat"
          />
          <div class="hint">
            该配方适用的 dsh 运行时区间，写法同 npm semver：<code>&gt;=0.2.2-rc.5 &lt;0.3.0</code>、
            <code>^0.2.0</code>、<code>0.2.2-rc.5</code>。<code>*</code> 表示不限版本。
            保存时与所选插件/技能目录里定的区间求交集，冲突当场提示 —— 不必等客户端 install
            时被 dsh 以「incompatible with dsh x.y.z」拒绝才发现。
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
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 140px">
            <el-option label="上架" :value="1" />
            <el-option label="下架" :value="0" />
          </el-select>
        </el-form-item>
        <el-divider content-position="left">授权（谁能管理 / 谁能使用）</el-divider>
        <el-form-item v-for="f in grantFields" :key="`f-${f.key}`" :label="f.label">
          <el-select
            v-model="form[f.key]"
            multiple
            filterable
            collapse-tags
            collapse-tags-tooltip
            style="width: 100%"
            :placeholder="f.placeholder"
          >
            <el-option v-for="opt in f.options" :key="`f-${f.key}-${opt.value}`" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <div class="hint">
            角色候选只列与配方相关的角色：持 <b>recipe:manage / recipe:use</b> 权限，或已经被授过配方的角色；
            发版、系统配置、菜单占位等无关角色不出现，避免配错对象。
            管理授权隐含使用；某人已有该配方「建议 Profile」下任一工作台的管理 / 使用权限时，
            对应的配方权限会自动继承，无需在此重复授；继承是单向的，配方授权不会反过来放开工作台权限。
            都没有授权的人看不到这条配方。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="grantVisible" title="配方授权" width="560px">
      <div class="hint" style="margin-bottom: 8px">
        {{ grantTarget?.titleZh }}（{{ grantTarget?.recipeCode }}）· 建议 Profile {{ grantTarget?.suggestedProfile }}
      </div>
      <el-form label-width="96px">
        <el-form-item v-for="f in grantFields" :key="`g-${f.key}`" :label="f.label">
          <el-select
            v-model="grantEditing[f.key]"
            multiple
            filterable
            collapse-tags
            collapse-tags-tooltip
            style="width: 100%"
            :placeholder="f.placeholder"
          >
            <el-option v-for="opt in f.options" :key="`g-${f.key}-${opt.value}`" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div class="hint">
        管理授权隐含使用；你清空某一组即「不额外授权」。该配方建议 Profile 下工作台的权限仍会自动继承。
      </div>
      <template #footer>
        <el-button @click="grantVisible = false">取消</el-button>
        <el-button type="primary" @click="submitGrants">保存授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.recipe-manage-head {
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
.sub-text {
  color: #909399;
  font-size: 12px;
}
.bundle-line {
  font-size: 12px;
  line-height: 1.6;
  word-break: break-all;
}
.asset-group {
  margin-bottom: 4px;
}
.asset-tag {
  display: inline-block;
  margin-bottom: 2px;
  padding: 0 6px;
  border-radius: 4px;
  font-size: 11px;
  color: #409eff;
  background: #ecf5ff;
}
.asset-tag-skill {
  color: #67c23a;
  background: #f0f9eb;
}
.asset-more {
  display: inline-block;
  margin-top: 2px;
  color: #409eff;
  font-size: 12px;
  cursor: pointer;
}
.asset-more:hover {
  text-decoration: underline;
}
/* 浮层里可能有一两百条规格：固定高度内滚动，不铺满整屏。 */
.asset-pop {
  max-height: 240px;
  overflow-y: auto;
  padding-right: 6px;
}
/* 授权摘要：管理 / 使用两个计数徽标，配合「授权」按钮快速改。 */
.grant-counts {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-bottom: 2px;
}
.grant-badge {
  display: inline-block;
  padding: 0 6px;
  border-radius: 4px;
  font-size: 11px;
  color: #e6a23c;
  background: #fdf6ec;
}
.grant-badge-use {
  color: #409eff;
  background: #ecf5ff;
}
/* 徽标即入口：点「管理」看管理档明细，点「使用」看使用档明细 */
.grant-badge-click {
  cursor: pointer;
  user-select: none;
}
.grant-badge-click:hover {
  filter: brightness(0.94);
}
.grant-detail {
  max-height: 320px;
  overflow-y: auto;
}
.grant-group {
  padding: 6px 0;
  border-bottom: 1px dashed #ebeef5;
}
.grant-group:last-of-type {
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
.grant-note {
  margin-top: 6px;
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}
</style>
