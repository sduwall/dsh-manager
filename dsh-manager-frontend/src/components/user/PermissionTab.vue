<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { listPermissions, updatePermission, type PermissionInfo } from '@/api/rbac'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canManage = computed(() => auth.can('permission:manage'))

const loading = ref(false)
const permissions = ref<PermissionInfo[]>([])
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ permissionCode: '', permissionName: '', description: '' })
const rules: FormRules = {
  permissionName: [{ required: true, message: '请输入权限名称', trigger: 'blur' }],
}

async function load() {
  loading.value = true
  try {
    permissions.value = await listPermissions()
  } catch {
    permissions.value = []
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())

function openEdit(row: PermissionInfo) {
  form.permissionCode = row.permissionCode
  form.permissionName = row.permissionName
  form.description = row.description || ''
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  submitting.value = true
  try {
    await updatePermission({
      permissionCode: form.permissionCode,
      permissionName: form.permissionName.trim(),
      description: form.description || undefined,
    })
    ElMessage.success('权限点已保存')
    dialogVisible.value = false
    await load()
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="tab-panel">
    <div class="tab-actions">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </div>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      class="tab-hint"
      title="权限编码是后端接口的鉴权契约，随版本发布登记，运行时不支持新增或删除；此处可维护名称与说明。"
    />

    <el-table v-loading="loading" :data="permissions" border stripe class="tab-table">
      <el-table-column prop="permissionCode" label="权限编码" min-width="170" />
      <el-table-column prop="permissionName" label="权限名称" min-width="130" />
      <el-table-column prop="description" label="说明" min-width="220" show-overflow-tooltip />
      <el-table-column label="已授予角色" min-width="150">
        <template #default="{ row }">
          <el-tag v-for="r in row.roles || []" :key="r" size="small" class="tag-gap">{{ r }}</el-tag>
          <span v-if="!row.roles?.length">-</span>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="90" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canManage" link type="primary" @click="openEdit(row)">编辑</el-button>
          <span v-else>-</span>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" title="编辑权限点" width="480px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="权限编码">
          <el-input v-model="form.permissionCode" disabled />
        </el-form-item>
        <el-form-item label="权限名称" prop="permissionName">
          <el-input v-model="form.permissionName" />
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
.tag-gap {
  margin: 0 4px 4px 0;
}
</style>
