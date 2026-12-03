<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createWorkspaceRole,
  deleteWorkspaceRole,
  listWorkspaceRoles,
  updateWorkspaceRole,
  type WorkspaceItem,
  type WorkspaceOptions,
  type WorkspaceRoleItem,
  type WorkspaceRolePayload,
} from '@/api/workspace'

/** 工作台本地角色与成员维护：角色只归属当前选中的工作台。 */
const props = defineProps<{
  workspaces: WorkspaceItem[]
  users: WorkspaceOptions['users']
}>()
const emit = defineEmits<{ changed: [] }>()

const manageable = computed(() => props.workspaces.filter((w) => w.canManage))
const selectedId = ref<number | null>(null)
const roles = ref<WorkspaceRoleItem[]>([])
const loading = ref(false)

const selectedWorkspace = computed(() =>
  manageable.value.find((w) => w.id === selectedId.value) ?? null
)

watch(
  manageable,
  (list) => {
    if (!list.some((w) => w.id === selectedId.value)) {
      selectedId.value = list[0]?.id ?? null
    }
  },
  { immediate: true }
)

watch(selectedId, () => {
  void load()
})

function userLabel(sub: string): string {
  const hit = props.users.find((u) => u.sub === sub)
  return hit ? `${hit.username || sub}（${hit.displayName || sub}）` : sub
}

async function load() {
  if (selectedId.value == null) {
    roles.value = []
    return
  }
  loading.value = true
  try {
    roles.value = await listWorkspaceRoles(selectedId.value)
  } catch {
    roles.value = []
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void load()
})

// ===== 角色新增 / 编辑 =====
const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<WorkspaceRolePayload>({
  roleCode: '',
  roleName: '',
  description: '',
  memberSubs: [],
})
const rules: FormRules = {
  roleCode: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9_]*$/, message: '大写字母开头，仅含大写字母、数字、下划线', trigger: 'blur' },
  ],
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
}

function openCreate() {
  editingId.value = null
  form.roleCode = ''
  form.roleName = ''
  form.description = ''
  form.memberSubs = []
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(row: WorkspaceRoleItem) {
  editingId.value = row.id
  form.roleCode = row.roleCode
  form.roleName = row.roleName
  form.description = row.description || ''
  form.memberSubs = [...(row.memberSubs || [])]
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function submit() {
  if (selectedWorkspace.value == null) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return
  saving.value = true
  const payload: WorkspaceRolePayload = {
    roleCode: form.roleCode.trim().toUpperCase(),
    roleName: form.roleName.trim(),
    description: form.description || '',
    memberSubs: form.memberSubs,
  }
  try {
    if (editingId.value != null) {
      await updateWorkspaceRole(editingId.value, payload)
      ElMessage.success('角色已更新')
    } else {
      await createWorkspaceRole(selectedWorkspace.value.id, payload)
      ElMessage.success('角色已创建')
    }
    dialogVisible.value = false
    await load()
    emit('changed')
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onDelete(row: WorkspaceRoleItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除角色「${row.roleName}（${row.roleCode}）」？该角色的授权与成员会一并移除。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
  ).catch(() => false)
  if (confirmed === false) return
  try {
    await deleteWorkspaceRole(row.id)
    ElMessage.success('角色已删除')
    await load()
    emit('changed')
  } catch {
    /* 拦截器已提示 */
  }
}
</script>

<template>
  <el-card class="page-card role-panel">
    <template #header>
      <div class="panel-head">
        <span>工作台角色与成员</span>
        <div class="panel-actions">
          <el-select
            v-model="selectedId"
            placeholder="选择工作台"
            style="width: 240px"
            :disabled="!manageable.length"
          >
            <el-option
              v-for="w in manageable"
              :key="w.id"
              :label="`${w.titleZh}（${w.workspaceCode}）`"
              :value="w.id"
            />
          </el-select>
          <el-button :icon="Refresh" :disabled="selectedId == null" @click="load">刷新</el-button>
          <el-button
            v-if="selectedId != null"
            type="primary"
            :icon="Plus"
            @click="openCreate"
          >新增角色</el-button>
        </div>
      </div>
    </template>

    <div class="hint" style="margin-bottom: 10px">
      角色与场景绑定：<code>scene_code = WORKSPACE</code>，且只归属当前选中的工作台。
      编辑工作台时只会看到这里创建的角色，不会再列出其他场景的全局角色；角色编码创建后不可修改。
    </div>

    <el-empty v-if="!manageable.length" description="当前账号没有可管理的工作台，无法维护工作台角色" />
    <el-table v-else :data="roles" v-loading="loading" border stripe>
      <el-table-column prop="roleCode" label="角色编码" min-width="140" />
      <el-table-column prop="roleName" label="角色名称" min-width="140" />
      <el-table-column prop="description" label="说明" min-width="180" show-overflow-tooltip />
      <el-table-column label="成员" min-width="260">
        <template #default="{ row }">
          <template v-if="row.memberSubs?.length">
            <el-tag
              v-for="sub in row.memberSubs"
              :key="sub"
              size="small"
              type="info"
              class="member-tag"
            >
              {{ userLabel(sub) }}
            </el-tag>
          </template>
          <span v-else class="sub-text">未分配成员</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId != null ? '编辑工作台角色' : '新增工作台角色'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="角色编码" prop="roleCode">
          <el-input
            v-model="form.roleCode"
            :disabled="editingId != null"
            placeholder="如 REVIEWER"
          />
          <div class="hint">仅当前工作台内唯一；创建后不可修改，授权按编码引用。</div>
        </el-form-item>
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" placeholder="如 审核员" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="成员">
          <el-select
            v-model="form.memberSubs"
            multiple
            filterable
            style="width: 100%"
            placeholder="从系统用户中选择，可多选"
          >
            <el-option
              v-for="user in users"
              :key="user.sub"
              :label="`${user.username || user.sub}（${user.displayName || user.sub}）`"
              :value="user.sub"
            />
          </el-select>
          <div class="hint">成员按角色参与工作台授权；覆盖式保存，取消勾选即移除成员。</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </el-card>
</template>

<style scoped>
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.panel-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}
.sub-text {
  color: #909399;
  font-size: 12px;
}
.member-tag {
  margin: 2px 6px 2px 0;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
