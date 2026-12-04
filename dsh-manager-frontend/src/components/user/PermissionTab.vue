<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { pagePermissions, updatePermission, type PermissionInfo } from '@/api/rbac'
import { useAuthStore } from '@/stores/auth'
import { usePagination } from '@/composables/usePagination'

const auth = useAuthStore()
const canManage = computed(() => auth.can('permission:manage'))

const loading = ref(false)
const permissions = ref<PermissionInfo[]>([])
/** 表格筛选：keyword 同时匹配权限编码与名称 */
const filters = reactive({ keyword: '' })
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ permissionCode: '', permissionName: '', description: '' })
const rules: FormRules = {
  permissionName: [{ required: true, message: '请输入权限名称', trigger: 'blur' }],
}

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(
  async (p, s) => {
    loading.value = true
    try {
      const res = await pagePermissions({
        page: p,
        size: s,
        keyword: filters.keyword.trim() || undefined,
      })
      permissions.value = res.list
      total.value = res.total
    } catch {
      permissions.value = []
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
  onSearch()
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
    <el-form :inline="true" class="tab-toolbar" @submit.prevent>
      <el-form-item label="关键词">
        <el-input
          v-model="filters.keyword"
          placeholder="权限编码 / 名称"
          clearable
          style="width: 200px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </el-form-item>
    </el-form>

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
.tag-gap {
  margin: 0 4px 4px 0;
}
</style>
