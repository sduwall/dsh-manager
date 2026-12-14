<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { CircleCheckFilled, Folder, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  batchGrantUserRoles,
  batchSetUserStatus,
  deleteUser,
  listAssignableRoles,
  listUsers,
  registerUser,
  updateUser,
  type RegisterPayload,
  type UserInfo,
  type UserRoleGrant,
  type UserUpdatePayload,
} from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { usePagination } from '@/composables/usePagination'
import { listMenus, listPermissions, menuRoleCode, pageRoles, type MenuInfo, type PermissionInfo } from '@/api/rbac'
import RoleMenusTree from '@/components/user/RoleMenusTree.vue'

const auth = useAuthStore()
const canManageAny = computed(() => auth.can('user:update:any'))
const canDelete = computed(() => auth.can('user:delete'))

const loading = ref(false)
const list = ref<UserInfo[]>([])
const roleOptions = ref<string[]>([])
/** 功能角色（排除 MENU_* 自动菜单角色），编辑资料时不让菜单角色混进角色下拉。 */
const functionalRoleOptions = computed(() => roleOptions.value.filter((r) => !r.startsWith('MENU_')))
/**
 * 授权状态选项：选定具体角色时只看该角色的有效/过期（单角色无“部分”）；
 * 未选角色时按用户整体授权状态给互斥三态，避免“仅有效/仅过期”在混合用户上有交集。
 */
const grantStatusOptions = computed(() => {
  if (filters.roleCode) {
    return [
      { value: 'all', label: '全部' },
      { value: 'active', label: '该角色有效' },
      { value: 'expired', label: '该角色已过期' },
    ]
  }
  return [
    { value: 'all', label: '全部授权' },
    { value: 'active_all', label: '全部有效' },
    { value: 'partial', label: '部分过期' },
    { value: 'expired_all', label: '全部过期' },
  ]
})
/** 角色编码 → 中文名；列表和下拉优先显示中文，编码只在次要位置出现。 */
const roleNames = ref<Record<string, string>>({})
function roleLabel(code: string): string {
  return roleNames.value[code] || code
}
/** 功能角色授权明细（排除 MENU_*），含到期时间与过期标记；表格据此渲染到期状态。 */
function functionalGrantsOf(row: UserInfo): UserRoleGrant[] {
  return (row.roleGrants || []).filter((g) => !g.roleCode.startsWith('MENU_'))
}
/** 到期时间的紧凑展示：永久 / 已过期 / 月-日 时:分。 */
function expireText(g: UserRoleGrant): string {
  if (!g.expireTime) return '永久'
  return g.expired ? `已过期 ${g.expireTime.slice(5, 16)}` : g.expireTime.slice(5, 16)
}
function menuRoleCountOf(row: UserInfo): number {
  return (row.roles || []).filter((r) => r.startsWith('MENU_')).length
}
/** 该用户单独授权的菜单名称（点「菜单 N」时展示）。 */
function menuNamesOf(row: UserInfo): string[] {
  const owned = new Set(row.roles || [])
  return allMenus.value
    .filter((m) => m.routePath && owned.has(menuRoleCode(m.menuCode)))
    .map((m) => m.menuName)
}

/** 只读菜单树：点开「菜单 N」时按层级展示，已授权的叶子打勾。 */
interface MenuViewNode {
  code: string
  label: string
  group: boolean
  children: MenuViewNode[]
}
const menuViewTree = computed<MenuViewNode[]>(() => {
  const byParent = new Map<string, MenuInfo[]>()
  for (const menu of allMenus.value) {
    const key = menu.parentCode ?? ''
    const list = byParent.get(key) ?? []
    list.push(menu)
    byParent.set(key, list)
  }
  const build = (parentKey: string): MenuViewNode[] =>
    (byParent.get(parentKey) ?? []).map((menu) => ({
      code: menu.menuCode,
      label: menu.menuName,
      group: !menu.routePath,
      children: build(menu.menuCode),
    }))
  return build('')
})

function isMenuAuthorized(row: UserInfo, menuCode: string): boolean {
  return (row.roles || []).includes(menuRoleCode(menuCode))
}

async function ensureMenusLoaded(): Promise<boolean> {
  if (allMenus.value.length) return true
  menuLoading.value = true
  try {
    allMenus.value = await listMenus()
    return true
  } catch {
    ElMessage.error('菜单列表加载失败，请确认当前账号有 role:list 权限')
    return false
  } finally {
    menuLoading.value = false
  }
}
/** 编辑用户时保留其已有的菜单角色，避免改显示名把菜单授权一起清掉。 */
const hiddenMenuRoles = ref<string[]>([])
const canListMenus = computed(() => auth.can('role:list'))

/** 单用户菜单授权：勾选菜单 → 换算成对应的 MENU_* 角色。 */
const menuDialogVisible = ref(false)
const menuTarget = ref<UserInfo | null>(null)
const menuSaving = ref(false)
const menuChecked = ref<string[]>([])
const allMenus = ref<MenuInfo[]>([])
const menuLoading = ref(false)
/** 权限点编码 → 中文名，用于菜单树上的「需功能授权」提示。 */
const permissionNames = ref<Record<string, string>>({})
const filters = reactive({
  keyword: '',
  roleCode: '',
  enabled: '',
  grantStatus: 'all' as
    | 'all' | 'active' | 'expired' | 'active_all' | 'partial' | 'expired_all',
})

const dialogVisible = ref(false)
const submitting = ref(false)
const editing = ref<UserInfo | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  username: '',
  password: '',
  displayName: '',
  email: '',
  roleCodes: [] as string[],
  enabled: true,
})
/** 功能角色 code → 到期时间（yyyy-MM-dd HH:mm:ss）；null/缺省=永久。 */
const roleExpire = reactive<Record<string, string | null>>({})
/** MENU_* 角色的到期时间；菜单授权保存时原样带回，避免全量覆盖冲掉。 */
const menuExpire = reactive<Record<string, string | null>>({})

const dialogTitle = computed(() => (editing.value ? '编辑用户' : '新增用户'))
const rules = computed<FormRules>(() => ({
  username: editing.value
    ? []
    : [
        { required: true, message: '请输入登录名', trigger: 'blur' },
        { min: 3, max: 64, message: '长度 3~64', trigger: 'blur' },
        { pattern: /^[A-Za-z0-9_.-]+$/, message: '仅支持字母、数字、_ . -', trigger: 'blur' },
      ],
  password: editing.value
    ? [{ min: 8, max: 64, message: '留空则不修改，填写时长度 8~64', trigger: 'blur' }]
    : [
        { required: true, message: '请输入初始密码', trigger: 'blur' },
        { min: 8, max: 64, message: '长度 8~64', trigger: 'blur' },
      ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}))

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(
  async (p, s) => {
    loading.value = true
    try {
      const res = await listUsers({
        page: p,
        size: s,
        keyword: filters.keyword.trim() || undefined,
        roleCode: filters.roleCode || undefined,
        enabled: filters.enabled === '' ? undefined : filters.enabled === 'true',
        grantStatus: filters.grantStatus || 'all',
      })
      list.value = res.list
      total.value = res.total
    } catch {
      list.value = []
      total.value = 0
    } finally {
      loading.value = false
    }
  },
)

onMounted(async () => {
  await load()
  try {
    roleOptions.value = await listAssignableRoles()
  } catch {
    roleOptions.value = []
  }
  if (canListMenus.value) {
    try {
      const res = await pageRoles({ page: 1, size: 100 })
      roleNames.value = Object.fromEntries(res.list.map((r) => [r.roleCode, r.roleName]))
    } catch {
      roleNames.value = {}
    }
  }
  if (auth.can('permission:list')) {
    try {
      const items: PermissionInfo[] = await listPermissions()
      permissionNames.value = Object.fromEntries(items.map((p) => [p.permissionCode, p.permissionName]))
    } catch {
      permissionNames.value = {}
    }
  }
})

function onSearch() {
  page.value = 1
  void load()
}

function onReset() {
  filters.keyword = ''
  filters.roleCode = ''
  filters.enabled = ''
  filters.grantStatus = 'all'
  onSearch()
}

function resetForm() {
  form.username = ''
  form.password = ''
  form.displayName = ''
  form.email = ''
  form.roleCodes = ['USER']
  hiddenMenuRoles.value = []
  Object.keys(roleExpire).forEach((k) => delete roleExpire[k])
  Object.keys(menuExpire).forEach((k) => delete menuExpire[k])
  form.enabled = true
  formRef.value?.clearValidate()
}

/** 把功能角色（带到期）与 MENU_* 角色（保留原到期）组装成提交给后端的授权列表。 */
function buildRoleGrants(): UserRoleGrant[] {
  const functional = [...new Set(form.roleCodes)].map((code) => ({
    roleCode: code,
    expireTime: roleExpire[code] ?? null,
  }))
  const menus = [...new Set(hiddenMenuRoles.value)].map((code) => ({
    roleCode: code,
    expireTime: menuExpire[code] ?? null,
  }))
  return [...functional, ...menus]
}

function openCreate() {
  editing.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: UserInfo) {
  editing.value = row
  form.username = row.username
  form.password = ''
  form.displayName = row.displayName || ''
  form.email = row.email || ''
  // 优先用含到期时间的 roleGrants；旧后端缺该字段时回退 roles（全部按永久）。
  const grants: UserRoleGrant[] = row.roleGrants?.length
    ? row.roleGrants
    : (row.roles || []).map((code) => ({ roleCode: code, expireTime: null }))
  form.roleCodes = grants.filter((g) => !g.roleCode.startsWith('MENU_')).map((g) => g.roleCode)
  hiddenMenuRoles.value = grants.filter((g) => g.roleCode.startsWith('MENU_')).map((g) => g.roleCode)
  Object.keys(roleExpire).forEach((k) => delete roleExpire[k])
  Object.keys(menuExpire).forEach((k) => delete menuExpire[k])
  for (const g of grants) {
    if (g.roleCode.startsWith('MENU_')) menuExpire[g.roleCode] = g.expireTime
    else roleExpire[g.roleCode] = g.expireTime
  }
  form.enabled = row.enabled
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  submitting.value = true
  try {
    if (editing.value) {
      const payload: UserUpdatePayload = {
        displayName: form.displayName,
        email: form.email,
      }
      if (form.password) payload.password = form.password
      if (canManageAny.value) {
        // 功能角色带各自到期时间；MENU_* 角色原样保留（含其到期时间），编辑资料不改菜单
        payload.roleGrants = buildRoleGrants()
        payload.enabled = form.enabled
      }
      await updateUser(editing.value.sub, payload)
      ElMessage.success('保存成功')
    } else {
      const payload: RegisterPayload = {
        username: form.username.trim(),
        password: form.password,
        displayName: form.displayName || undefined,
        email: form.email || undefined,
      }
      // 注册恒授予 USER；管理员在新增表单里选了别的角色/停用/设了到期时，再按管理权限覆盖一次。
      const created = await registerUser(payload)
      const hasExpire = form.roleCodes.some((c) => !!roleExpire[c])
      if (canManageAny.value && (form.roleCodes.join(',') !== 'USER' || !form.enabled || hasExpire)) {
        await updateUser(created.sub, { roleGrants: buildRoleGrants(), enabled: form.enabled })
      }
      ElMessage.success('用户创建成功')
    }
    dialogVisible.value = false
    await load()
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: UserInfo) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除用户「${row.username}」？其刷新令牌与登录会话会一并失效。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return
  await deleteUser(row.sub)
  ElMessage.success('已删除')
  await load()
}

/* ---------------- 批量操作 ---------------- */
/** 勾选行（自己不可勾，后端也会跳过自己避免误停用） */
const selection = ref<UserInfo[]>([])
function onSelectionChange(rows: UserInfo[]) {
  selection.value = rows
}
function selectable(row: UserInfo): boolean {
  return row.sub !== auth.user.sub
}

const batchBusy = ref(false)
const batchRoleVisible = ref(false)
const batchRoles = ref<string[]>([])
/** 批量追加角色的统一到期时间；null=永久，仅对本次新授予的角色生效。 */
const batchExpire = ref<string | null>(null)

async function batchSetStatus(enabled: boolean) {
  const subs = selection.value.map((r) => r.sub)
  if (!subs.length) return
  const verb = enabled ? '启用' : '停用'
  const confirmed = await ElMessageBox.confirm(
    `确认${verb}选中的 ${subs.length} 个用户？${enabled ? '' : '停用后其刷新令牌立即失效，无法再登录。'}`,
    `${verb}确认`,
    { type: 'warning', confirmButtonText: verb, cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return
  batchBusy.value = true
  try {
    const affected = await batchSetUserStatus(subs, enabled)
    ElMessage.success(`已${verb} ${affected} 个用户`)
    await load()
  } finally {
    batchBusy.value = false
  }
}

function openBatchRoles() {
  batchRoles.value = []
  batchExpire.value = null
  batchRoleVisible.value = true
}

async function submitBatchRoles() {
  if (!batchRoles.value.length) {
    ElMessage.warning('请选择要追加的角色')
    return
  }
  batchBusy.value = true
  try {
    const affected = await batchGrantUserRoles(
      selection.value.map((r) => r.sub),
      batchRoles.value,
      batchExpire.value,
    )
    ElMessage.success(`已为 ${affected} 个用户追加角色，刷新令牌后生效`)
    batchRoleVisible.value = false
    await load()
  } finally {
    batchBusy.value = false
  }
}

/** 叶子菜单（有路由的）才对应一个 MENU_* 角色；分组只作为树的容器。 */function leafMenus(): MenuInfo[] {
  return allMenus.value.filter((m) => !!m.routePath)
}

async function openMenuGrant(row: UserInfo) {
  if (!(await ensureMenusLoaded())) return
  menuTarget.value = row
  const owned = new Set(row.roles || [])
  menuChecked.value = leafMenus()
    .filter((m) => owned.has(menuRoleCode(m.menuCode)))
    .map((m) => m.menuCode)
  menuDialogVisible.value = true
}

async function saveMenuGrant() {
  if (!menuTarget.value) return
  menuSaving.value = true
  try {
    const leaves = leafMenus()
    const checked = new Set(menuChecked.value)
    // 勾父菜单时 el-tree 会把叶子一起勾上，所以按叶子换算角色即可
    const menuRoles = leaves.filter((m) => checked.has(m.menuCode)).map((m) => menuRoleCode(m.menuCode))
    // 功能角色保留各自到期时间；菜单角色已存在则保留原到期，新勾选的默认永久。
    const existingGrants: UserRoleGrant[] = menuTarget.value.roleGrants?.length
      ? menuTarget.value.roleGrants
      : (menuTarget.value.roles || []).map((code) => ({ roleCode: code, expireTime: null }))
    const functionalGrants = existingGrants.filter((g) => !g.roleCode.startsWith('MENU_'))
    const menuGrants: UserRoleGrant[] = menuRoles.map((code) => ({
      roleCode: code,
      expireTime: existingGrants.find((g) => g.roleCode === code)?.expireTime ?? null,
    }))
    const roleGrants = [...functionalGrants, ...menuGrants]
    await updateUser(menuTarget.value.sub, { roleGrants })
    menuTarget.value.roles = [...functionalGrants.map((g) => g.roleCode), ...menuRoles]
    ElMessage.success('菜单授权已保存，该用户下次刷新令牌后生效')
    menuDialogVisible.value = false
    await load()
  } finally {
    menuSaving.value = false
  }
}
</script>

<template>
  <div class="tab-panel">
    <el-form :inline="true" class="tab-toolbar" @submit.prevent>
      <el-form-item label="登录名">
        <el-input v-model="filters.keyword" placeholder="按前缀搜索" clearable style="width: 180px" />
      </el-form-item>
      <el-form-item label="角色">
        <el-select
          v-model="filters.roleCode"
          placeholder="全部"
          clearable
          style="width: 150px"
          @change="filters.grantStatus = 'all'"
        >
          <el-option v-for="r in roleOptions" :key="r" :label="r" :value="r" />
        </el-select>
      </el-form-item>
      <el-form-item label="授权状态">
        <el-select v-model="filters.grantStatus" style="width: 150px">
          <el-option
            v-for="o in grantStatusOptions"
            :key="o.value"
            :label="o.label"
            :value="o.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.enabled" placeholder="全部" clearable style="width: 120px">
          <el-option label="启用" value="true" />
          <el-option label="停用" value="false" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </el-form-item>
    </el-form>

    <div class="tab-actions">
      <el-button v-if="canManageAny" type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <template v-if="canManageAny && selection.length">
        <span class="batch-hint">已选 {{ selection.length }} 人</span>
        <el-button :loading="batchBusy" @click="batchSetStatus(true)">批量启用</el-button>
        <el-button :loading="batchBusy" @click="batchSetStatus(false)">批量停用</el-button>
        <el-button :loading="batchBusy" @click="openBatchRoles">批量授权角色</el-button>
      </template>
    </div>

    <el-table
      v-loading="loading"
      :data="list"
      border
      stripe
      class="tab-table"
      row-key="sub"
      @selection-change="onSelectionChange"
    >
      <el-table-column type="selection" width="42" :selectable="selectable" />
      <el-table-column prop="username" label="登录名" min-width="130" />
      <el-table-column prop="displayName" label="显示名" min-width="120" />
      <el-table-column prop="email" label="邮箱" min-width="170" show-overflow-tooltip />
      <el-table-column label="角色" min-width="150">
        <template #default="{ row }">
          <el-tag
            v-for="g in functionalGrantsOf(row)"
            :key="g.roleCode"
            size="small"
            :type="g.expired ? 'info' : ''"
            class="role-tag"
            :title="g.expireTime ? `到期时间：${g.expireTime}` : '永久授权'"
          >
            {{ roleLabel(g.roleCode) }}
            <span v-if="g.expireTime" class="role-expire" :class="{ 'is-expired': g.expired }">
              {{ expireText(g) }}
            </span>
          </el-tag>
          <el-popover
            v-if="canListMenus && menuRoleCountOf(row)"
            trigger="click"
            placement="top"
            :width="330"
            @show="ensureMenusLoaded"
          >
            <template #reference>
              <el-tag size="small" type="success" class="role-tag menu-tag" title="点击查看已授权菜单">
                菜单 {{ menuRoleCountOf(row) }}
              </el-tag>
            </template>
            <div class="menu-pop">
              <div class="menu-pop-title">{{ row.displayName || row.username }} 单独授权的菜单</div>
              <div v-if="menuLoading" class="menu-pop-empty">加载中…</div>
              <el-tree
                v-else-if="menuNamesOf(row).length"
                :data="menuViewTree"
                :props="{ children: 'children', label: 'label' }"
                node-key="code"
                default-expand-all
                :expand-on-click-node="false"
                class="menu-view-tree"
              >
                <template #default="{ data }">
                  <span class="menu-view-node">
                    <el-icon v-if="data.group" class="menu-view-folder"><Folder /></el-icon>
                    <el-icon
                      v-else-if="isMenuAuthorized(row, data.code)"
                      class="menu-view-check"
                    >
                      <CircleCheckFilled />
                    </el-icon>
                    <span v-else class="menu-view-dot" />
                    <span :class="{ 'menu-view-on': !data.group && isMenuAuthorized(row, data.code) }">
                      {{ data.label }}
                    </span>
                  </span>
                </template>
              </el-tree>
              <div v-else class="menu-pop-empty">未单独授权菜单（可能仅通过功能角色继承）</div>
            </div>
          </el-popover>
          <el-tag
            v-else-if="menuRoleCountOf(row)"
            size="small"
            type="success"
            class="role-tag"
          >
            菜单 {{ menuRoleCountOf(row) }}
          </el-tag>
          <span v-if="!functionalGrantsOf(row).length && !menuRoleCountOf(row)">-</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
            {{ row.enabled ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canManageAny" link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="canManageAny && canListMenus" link type="primary" @click="openMenuGrant(row)">
            菜单授权
          </el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
          <span v-if="!canManageAny && !canDelete">-</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      class="tab-pagination"
      background
      layout="total, sizes, prev, pager, next"
      :current-page="page"
      :page-size="size"
      :total="total"
      :page-sizes="pageSizes"
      @size-change="handleSizeChange"
      @current-change="handleCurrentChange"
    />

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="登录名" prop="username">
          <el-input v-model="form.username" :disabled="!!editing" placeholder="字母、数字、_ . -" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password
                    :placeholder="editing ? '留空表示不修改' : '至少 8 位'" />
        </el-form-item>
        <el-form-item label="显示名" prop="displayName">
          <el-input v-model="form.displayName" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item v-if="canManageAny" label="功能角色">
          <el-select v-model="form.roleCodes" multiple style="width: 100%">
            <el-option v-for="r in functionalRoleOptions" :key="r" :label="roleLabel(r)" :value="r">
              <span>{{ roleLabel(r) }}</span>
              <span class="role-code">{{ r }}</span>
            </el-option>
          </el-select>
          <div v-for="code in form.roleCodes" :key="code" class="role-expire-row">
            <span class="role-expire-label">{{ roleLabel(code) }}</span>
            <el-date-picker
              v-model="roleExpire[code]"
              type="datetime"
              size="small"
              format="YYYY-MM-DD HH:mm"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="留空 = 永久"
              clearable
              style="width: 230px"
            />
          </div>
          <div class="role-hint">
            到期时间留空表示永久；到期后该角色自动失效（已签发令牌最长 1 小时内仍有效），可在此续期。
            菜单入口请用列表里的「菜单授权」单独勾选，不再混在角色里。
          </div>
        </el-form-item>
        <el-form-item v-if="canManageAny" label="状态">
          <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="menuDialogVisible"
      :title="`菜单授权 - ${menuTarget?.displayName || menuTarget?.username || ''}`"
      width="600px"
      destroy-on-close
    >
      <p class="menu-hint">
        直接勾选该用户能看到的菜单：勾父菜单会带上整棵子树，只勾子菜单则只放开这一个入口。
        保存后会给该用户分配对应的菜单角色，用户下次刷新令牌后生效。
        这里只显示「按人单独授权」的菜单，通过功能角色继承来的菜单不会出现在树上。
        标「需功能授权」的菜单，进页面后改数据/审批等动作还要另外分配权限点。
      </p>
      <div v-loading="menuLoading">
        <RoleMenusTree v-if="!menuLoading" v-model="menuChecked" :permission-names="permissionNames" />
      </div>
      <template #footer>
        <el-button @click="menuDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="menuSaving" @click="saveMenuGrant">保存授权</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchRoleVisible" title="批量授权角色" width="460px">
      <p class="menu-hint">
        给选中的 {{ selection.length }} 个用户追加角色（只追加、不清空原有角色）；菜单角色请到单人「菜单授权」里维护。
        角色变更后该用户下次刷新令牌生效。
      </p>
      <el-select
        v-model="batchRoles"
        multiple
        filterable
        placeholder="选择要追加的角色"
        style="width: 100%"
      >
        <el-option
          v-for="r in functionalRoleOptions"
          :key="r"
          :label="roleLabel(r)"
          :value="r"
        />
      </el-select>
      <div class="batch-expire">
        <span class="batch-expire-label">到期时间</span>
        <el-date-picker
          v-model="batchExpire"
          type="datetime"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
          placeholder="留空 = 永久（仅对本次新授予的角色生效）"
          clearable
          style="flex: 1"
        />
      </div>
      <template #footer>
        <el-button @click="batchRoleVisible = false">取消</el-button>
        <el-button type="primary" :loading="batchBusy" @click="submitBatchRoles">确认追加</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.tab-panel {
  padding: 0 4px 8px;
}
.tab-toolbar {  display: flex;
  flex-wrap: wrap;
  gap: 0 8px;
  padding: 14px 16px 2px;
  margin-bottom: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}
.tab-toolbar :deep(.el-form-item) {
  margin-bottom: 12px;
}
.tab-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}
.batch-hint {
  color: #409eff;
  font-size: 13px;
  margin-left: 4px;
}
.tab-table {
  width: 100%;
  background: #fff;
  border-radius: 8px;
  overflow: hidden;
}
.tab-pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
.role-tag {
  margin-right: 4px;
}
.role-code {
  float: right;
  margin-left: 16px;
  color: #a8abb2;
  font-family: Consolas, monospace;
  font-size: 12px;
}
.role-hint {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}
.role-expire {
  margin-left: 4px;
  font-size: 11px;
  color: #909399;
}
.role-expire.is-expired {
  color: #909399;
  text-decoration: line-through;
}
.role-expire-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 8px;
}
.role-expire-label {
  flex: 0 0 110px;
  font-size: 13px;
  color: #606266;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.batch-expire {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 14px;
}
.batch-expire-label {
  flex: 0 0 56px;
  font-size: 13px;
  color: #606266;
}
.menu-hint {
  margin: 0 0 12px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.7;
}
.menu-pop-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 8px;
}
.menu-view-tree {
  max-height: 340px;
  overflow-y: auto;
}
.menu-view-tree :deep(.el-tree-node__content) { height: 26px; }
.menu-view-node {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: #909399;
}
.menu-view-folder { color: #b1b3b8; }
.menu-view-check { color: #67c23a; }
.menu-view-dot {
  width: 7px;
  height: 7px;
  border: 1px solid #c0c4cc;
  border-radius: 50%;
  margin: 0 3px;
}
.menu-view-on { color: #303133; font-weight: 500; }
.menu-pop-empty {
  font-size: 13px;
  color: #909399;
  line-height: 1.7;
}
.menu-tag { cursor: pointer; }
</style>
