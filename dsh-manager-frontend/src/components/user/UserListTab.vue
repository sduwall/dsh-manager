<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  deleteUser,
  listAssignableRoles,
  listUsers,
  registerUser,
  updateUser,
  type RegisterPayload,
  type UserInfo,
  type UserUpdatePayload,
} from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { usePagination } from '@/composables/usePagination'

const auth = useAuthStore()
const canManageAny = computed(() => auth.can('user:update:any'))
const canDelete = computed(() => auth.can('user:delete'))

const loading = ref(false)
const list = ref<UserInfo[]>([])
const roleOptions = ref<string[]>([])
const filters = reactive({ keyword: '', roleCode: '', enabled: '' })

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

const { page, size, total, load, handleSizeChange, handleCurrentChange } = usePagination(
  async (p, s) => {
    loading.value = true
    try {
      const res = await listUsers({
        page: p,
        size: s,
        keyword: filters.keyword.trim() || undefined,
        roleCode: filters.roleCode || undefined,
        enabled: filters.enabled === '' ? undefined : filters.enabled === 'true',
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
})

function onSearch() {
  page.value = 1
  void load()
}

function onReset() {
  filters.keyword = ''
  filters.roleCode = ''
  filters.enabled = ''
  onSearch()
}

function resetForm() {
  form.username = ''
  form.password = ''
  form.displayName = ''
  form.email = ''
  form.roleCodes = ['USER']
  form.enabled = true
  formRef.value?.clearValidate()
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
  form.roleCodes = [...(row.roles || [])]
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
        payload.roleCodes = form.roleCodes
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
      // 注册恒授予 USER；管理员在新增表单里选了别的角色/停用时，再按管理权限覆盖一次。
      const created = await registerUser(payload)
      if (canManageAny.value && (form.roleCodes.join(',') !== 'USER' || !form.enabled)) {
        await updateUser(created.sub, { roleCodes: form.roleCodes, enabled: form.enabled })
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
</script>

<template>
  <div class="tab-panel">
    <el-form :inline="true" class="tab-toolbar" @submit.prevent>
      <el-form-item label="登录名">
        <el-input v-model="filters.keyword" placeholder="按前缀搜索" clearable style="width: 180px" />
      </el-form-item>
      <el-form-item label="角色">
        <el-select v-model="filters.roleCode" placeholder="全部" clearable style="width: 150px">
          <el-option v-for="r in roleOptions" :key="r" :label="r" :value="r" />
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
    </div>

    <el-table v-loading="loading" :data="list" border stripe class="tab-table">
      <el-table-column prop="username" label="登录名" min-width="130" />
      <el-table-column prop="displayName" label="显示名" min-width="120" />
      <el-table-column prop="email" label="邮箱" min-width="170" show-overflow-tooltip />
      <el-table-column label="角色" min-width="130">
        <template #default="{ row }">
          <el-tag v-for="r in row.roles" :key="r" size="small" class="role-tag">{{ r }}</el-tag>
          <span v-if="!row.roles?.length">-</span>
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
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canManageAny" link type="primary" @click="openEdit(row)">编辑</el-button>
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
      :page-sizes="[10, 20, 50, 100]"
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
        <el-form-item v-if="canManageAny" label="角色">
          <el-select v-model="form.roleCodes" multiple style="width: 100%">
            <el-option v-for="r in roleOptions" :key="r" :label="r" :value="r" />
          </el-select>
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
.role-tag {
  margin-right: 4px;
}
</style>
