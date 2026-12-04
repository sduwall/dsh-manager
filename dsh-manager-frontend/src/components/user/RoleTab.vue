<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  createRole,
  deleteRole,
  listPermissions,
  listRoleRecipeGrants,
  pageRoles,
  setRoleMenus,
  setRolePermissions,
  setRoleRecipeGrants,
  updateRole,
  type PermissionInfo,
  type RoleInfo,
  type RoleRecipeGrant,
  type RoleSavePayload,
} from '@/api/rbac'
import RoleMenusTree from '@/components/user/RoleMenusTree.vue'
import { useAuthStore } from '@/stores/auth'
import { usePagination } from '@/composables/usePagination'

const auth = useAuthStore()
const canManage = computed(() => auth.can('role:manage'))
const canListPermissions = computed(() => auth.can('permission:list'))

const loading = ref(false)
const roles = ref<RoleInfo[]>([])
const permissions = ref<PermissionInfo[]>([])
/** 权限点编码 → 中文名：菜单树标签不再直接展示英文编码。 */
const permissionNames = computed<Record<string, string>>(() =>
  Object.fromEntries(permissions.value.map((p) => [p.permissionCode, p.permissionName])),
)
/** 表格筛选：keyword 匹配角色编码/名称，builtin 按内置与否过滤 */
const filters = reactive({ keyword: '', builtin: '' })

const dialogVisible = ref(false)
const submitting = ref(false)
const editing = ref<RoleInfo | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({ roleCode: '', roleName: '', description: '' })
const rules: FormRules = {
  roleCode: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9_]*$/, message: '大写字母开头，仅含大写字母、数字、下划线', trigger: 'blur' },
  ],
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
}

const permDialogVisible = ref(false)
const permSubmitting = ref(false)
const permTarget = ref<RoleInfo | null>(null)
const checkedPermissions = ref<string[]>([])

/** 「关联菜单」对话框：配置角色 ↔ 菜单的对应关系。 */
const menuDialogVisible = ref(false)
const menuSubmitting = ref(false)
const menuTarget = ref<RoleInfo | null>(null)
const checkedMenus = ref<string[]>([])
/** 内置管理员必须保留管理权限，避免把系统锁死（服务端也会校验）。 */
const isLocked = (code: string) =>
  permTarget.value?.roleCode === 'ADMIN' && code === 'role:manage'

/** 「配方授权」对话框：配方按条授权、按角色生效（RBAC 集中维护）。 */
const recipeDialogVisible = ref(false)
const recipeSubmitting = ref(false)
const recipeLoading = ref(false)
const recipeTarget = ref<RoleInfo | null>(null)
const recipeRows = ref<RoleRecipeGrant[]>([])
/** recipeId → 授权档位；''=未授权。用 Record 而不是改写 row，避免把只读回显和编辑状态混在一起。 */
const recipeChoices = reactive<Record<number, '' | 'USE' | 'MANAGE'>>({})

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(
  async (p, s) => {
    loading.value = true
    try {
      const res = await pageRoles({
        page: p,
        size: s,
        keyword: filters.keyword.trim() || undefined,
        builtin: filters.builtin === '' ? undefined : filters.builtin === 'true',
      })
      roles.value = res.list
      total.value = res.total
    } catch {
      roles.value = []
      total.value = 0
    } finally {
      loading.value = false
    }
  },
)

function onSearch() {
  page.value = 1
  void load()
}

function onReset() {
  filters.keyword = ''
  filters.builtin = ''
  onSearch()
}

onMounted(async () => {
  await load()
  if (canListPermissions.value) {
    try {
      permissions.value = await listPermissions()
    } catch {
      permissions.value = []
    }
  }
})

function openCreate() {
  editing.value = null
  form.roleCode = ''
  form.roleName = ''
  form.description = ''
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(row: RoleInfo) {
  editing.value = row
  form.roleCode = row.roleCode
  form.roleName = row.roleName
  form.description = row.description || ''
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  submitting.value = true
  try {
    const payload: RoleSavePayload = {
      roleName: form.roleName.trim(),
      description: form.description || undefined,
    }
    if (editing.value) {
      await updateRole(editing.value.roleCode, payload)
      ElMessage.success('角色已保存')
    } else {
      await createRole({ ...payload, roleCode: form.roleCode.trim().toUpperCase() })
      ElMessage.success('角色已创建')
    }
    dialogVisible.value = false
    await load()
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: RoleInfo) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除角色「${row.roleName}（${row.roleCode}）」？该角色不能仍有关联用户。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return
  await deleteRole(row.roleCode)
  ElMessage.success('已删除')
  await load()
  // 删掉当前页最后一条时回退一页，避免停在空页上
  if (!roles.value.length && page.value > 1) {
    page.value -= 1
    await load()
  }
}

function openPermissions(row: RoleInfo) {
  permTarget.value = row
  checkedPermissions.value = [...(row.permissions || [])]
  permDialogVisible.value = true
}

async function submitPermissions() {
  if (!permTarget.value) return
  permSubmitting.value = true
  try {
    await setRolePermissions(permTarget.value.roleCode, checkedPermissions.value)
    ElMessage.success('权限已更新，用户下次刷新令牌后生效')
    permDialogVisible.value = false
    await load()
  } finally {
    permSubmitting.value = false
  }
}

function openMenus(row: RoleInfo) {
  menuTarget.value = row
  checkedMenus.value = [...(row.menus || [])]
  menuDialogVisible.value = true
}

async function submitMenus() {
  if (!menuTarget.value) return
  menuSubmitting.value = true
  try {
    await setRoleMenus(menuTarget.value.roleCode, checkedMenus.value)
    ElMessage.success('菜单关联已更新，用户下次刷新令牌后生效')
    menuDialogVisible.value = false
    await load()
  } finally {
    menuSubmitting.value = false
  }
}

async function openRecipeGrants(row: RoleInfo) {
  recipeTarget.value = row
  recipeRows.value = []
  Object.keys(recipeChoices).forEach((key) => delete recipeChoices[Number(key)])
  recipeDialogVisible.value = true
  recipeLoading.value = true
  try {
    const rows = await listRoleRecipeGrants(row.roleCode)
    recipeRows.value = rows
    rows.forEach((item) => {
      recipeChoices[item.recipeId] = item.permission ?? ''
    })
  } catch {
    recipeRows.value = []
  } finally {
    recipeLoading.value = false
  }
}

async function submitRecipeGrants() {
  if (!recipeTarget.value) return
  recipeSubmitting.value = true
  try {
    const manageRecipeIds: number[] = []
    const useRecipeIds: number[] = []
    recipeRows.value.forEach((item) => {
      const choice = recipeChoices[item.recipeId]
      if (choice === 'MANAGE') manageRecipeIds.push(item.recipeId)
      else if (choice === 'USE') useRecipeIds.push(item.recipeId)
    })
    await setRoleRecipeGrants(recipeTarget.value.roleCode, { manageRecipeIds, useRecipeIds })
    ElMessage.success('配方授权已更新')
    recipeDialogVisible.value = false
  } finally {
    recipeSubmitting.value = false
  }
}
</script>

<template>
  <div class="tab-panel">
    <el-form :inline="true" class="tab-toolbar" @submit.prevent>
      <el-form-item label="关键词">
        <el-input
          v-model="filters.keyword"
          placeholder="角色编码 / 名称"
          clearable
          style="width: 200px"
        />
      </el-form-item>
      <el-form-item label="类型">
        <el-select v-model="filters.builtin" placeholder="全部" clearable style="width: 120px">
          <el-option label="内置" value="true" />
          <el-option label="自定义" value="false" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </el-form-item>
    </el-form>

    <div class="tab-actions">
      <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增角色</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </div>

    <el-alert
      v-if="canManage && !canListPermissions"
      type="warning"
      show-icon
      :closable="false"
      title="当前账号缺少 permission:list 权限，无法加载权限点列表，因此不能分配角色权限"
      class="tab-hint"
    />

    <el-table v-loading="loading" :data="roles" border stripe class="tab-table">
      <el-table-column prop="roleCode" label="角色编码" min-width="140" />
      <el-table-column prop="roleName" label="角色名称" min-width="140" />
      <el-table-column prop="description" label="说明" min-width="200" show-overflow-tooltip />
      <el-table-column label="内置" width="80">
        <template #default="{ row }">
          <el-tag :type="row.builtin ? 'warning' : 'info'" size="small">
            {{ row.builtin ? '内置' : '自定义' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="用户数" width="90" prop="userCount" />
      <el-table-column label="权限数" width="90">
        <template #default="{ row }">{{ row.permissions?.length ?? 0 }}</template>
      </el-table-column>
      <el-table-column label="关联菜单" width="100">
        <template #default="{ row }">
          <span v-if="row.menus?.length">{{ row.menus.length }}</span>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="360" fixed="right">
        <template #default="{ row }">
          <template v-if="canManage">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="openMenus(row)">关联菜单</el-button>
            <el-button link type="primary" @click="openRecipeGrants(row)">配方授权</el-button>
            <el-button v-if="canListPermissions" link type="primary" @click="openPermissions(row)">
              分配权限
            </el-button>
            <el-button link type="danger" :disabled="row.builtin" @click="onDelete(row)">删除</el-button>
          </template>
          <span v-else>-</span>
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

    <el-dialog
      v-model="dialogVisible"
      :title="editing ? '编辑角色' : '新增角色'"
      width="480px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="form.roleCode" :disabled="!!editing" placeholder="如 AUDITOR" />
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="permDialogVisible"
      :title="`分配权限 - ${permTarget?.roleName || ''}（${permTarget?.roleCode || ''}）`"
      width="560px"
      destroy-on-close
    >
      <p class="perm-hint">勾选后覆盖该角色原有权限；内置管理员的 role:manage 不可取消。</p>
      <el-checkbox-group v-model="checkedPermissions" class="perm-group">
        <el-checkbox
          v-for="p in permissions"
          :key="p.permissionCode"
          :value="p.permissionCode"
          :disabled="isLocked(p.permissionCode)"
          class="perm-item"
        >
          <span class="perm-code">{{ p.permissionCode }}</span>
          <span class="perm-name">{{ p.permissionName }}</span>
        </el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="permDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="permSubmitting" @click="submitPermissions">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="menuDialogVisible"
      :title="`关联菜单 - ${menuTarget?.roleName || ''}（${menuTarget?.roleCode || ''}）`"
      width="560px"
      destroy-on-close
    >
      <p class="perm-hint">
        勾选父菜单将包含其下全部菜单；只勾选子菜单则仅对该菜单生效，看不到同级其他菜单。
      </p>
      <RoleMenusTree v-model="checkedMenus" :permission-names="permissionNames" />
      <template #footer>
        <el-button @click="menuDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="menuSubmitting" @click="submitMenus">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="recipeDialogVisible"
      :title="`配方授权 - ${recipeTarget?.roleName || ''}（${recipeTarget?.roleCode || ''}）`"
      width="720px"
      destroy-on-close
    >
      <p class="perm-hint">
        配方按条授权，按角色生效：可管理隐含可使用，未授权则客户端配方广场与配方管理页都看不到。
        这里只覆盖该角色的授权行，配方页里授给具体用户的授权不受影响；配方权限也不会反向放开
        该 profile 下工作台的权限。
      </p>
      <el-table
        v-loading="recipeLoading"
        :data="recipeRows"
        border
        stripe
        size="small"
        max-height="420"
        empty-text="还没有配方，请先在「配方管理」里创建"
      >
        <el-table-column prop="recipeCode" label="配方码" min-width="150" />
        <el-table-column prop="titleZh" label="中文标题" min-width="140" />
        <el-table-column prop="suggestedProfile" label="建议 Profile" min-width="130" />
        <el-table-column label="权限" width="250">
          <template #default="{ row }">
            <el-radio-group v-model="recipeChoices[row.recipeId]" size="small">
              <el-radio-button value="">未授权</el-radio-button>
              <el-radio-button value="USE">仅使用</el-radio-button>
              <el-radio-button value="MANAGE">可管理</el-radio-button>
            </el-radio-group>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="recipeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="recipeSubmitting" @click="submitRecipeGrants">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.tab-panel {
  padding: 0 4px 8px;
}
.tab-toolbar {
  display: flex;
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
.tab-hint {
  margin-bottom: 16px;
}
.perm-hint {
  margin: 0 0 12px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.perm-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 360px;
  overflow-y: auto;
  padding: 12px 16px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}
.perm-item {
  margin-right: 0;
  height: auto;
  padding: 3px 0;
}
.perm-code {
  font-family: monospace;
}
.perm-name {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
}
</style>
