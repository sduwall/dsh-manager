<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createRole,
  deleteRole,
  listPermissions,
  listRoles,
  setRolePermissions,
  updateRole,
  type PermissionInfo,
  type RoleInfo,
  type RoleSavePayload,
} from '@/api/rbac'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.can('role:manage'))
const canListPermissions = computed(() => auth.can('permission:list'))

const loading = ref(false)
const roles = ref<RoleInfo[]>([])
const permissions = ref<PermissionInfo[]>([])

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
/** 内置管理员必须保留管理权限，避免把系统锁死（服务端也会校验）。 */
const isLocked = (code: string) =>
  permTarget.value?.roleCode === 'ADMIN' && code === 'role:manage'

async function load() {
  loading.value = true
  try {
    roles.value = await listRoles()
  } catch {
    roles.value = []
  } finally {
    loading.value = false
  }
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
</script>

<template>
  <div class="tab-panel">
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
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <template v-if="canManage">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="canListPermissions" link type="primary" @click="openPermissions(row)">
              分配权限
            </el-button>
            <el-button link type="danger" :disabled="row.builtin" @click="onDelete(row)">删除</el-button>
          </template>
          <span v-else>-</span>
        </template>
      </el-table-column>
    </el-table>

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
  </div>
</template>

<style scoped>
.tab-panel {
  padding: 0 4px 8px;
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
