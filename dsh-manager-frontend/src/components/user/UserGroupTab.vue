<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import {
  createUserGroup,
  deleteUserGroup,
  listGroupMembers,
  listUserGroups,
  setGroupMembers,
  updateUserGroup,
  type UserGroupInfo,
} from '@/api/userGroup'
import { batchGrantUserRoles, batchSetUserStatus, listAssignableRoles, listUsers, type UserInfo } from '@/api/user'
import { useAuthStore } from '@/stores/auth'

/**
 * 人员分组：把用户按团队/职责聚组，作为批量操作的选取单位。
 *
 * 分组不参与鉴权——进组不会带来权限，权限仍然只由角色与权限点决定。
 */
const auth = useAuthStore()
const canManage = computed(() => auth.can('user:update:any'))

const loading = ref(false)
const groups = ref<UserGroupInfo[]>([])

const dialogVisible = ref(false)
const editing = ref<UserGroupInfo | null>(null)
const saving = ref(false)
const form = reactive({ groupCode: '', groupName: '', description: '', sortOrder: 100 })

const memberVisible = ref(false)
const memberTarget = ref<UserGroupInfo | null>(null)
const memberSubs = ref<string[]>([])
const memberSaving = ref(false)
const userOptions = ref<UserInfo[]>([])
const userLoading = ref(false)

const roleOptions = ref<string[]>([])
const batchRoles = ref<string[]>([])
/** 组内批量追加角色的统一到期时间；null=永久，仅对新授予角色生效。 */
const batchExpire = ref<string | null>(null)
const batchBusy = ref(false)

async function load() {
  loading.value = true
  try {
    groups.value = await listUserGroups()
  } catch {
    groups.value = []
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  form.groupCode = ''
  form.groupName = ''
  form.description = ''
  form.sortOrder = 100
  dialogVisible.value = true
}

function openEdit(row: UserGroupInfo) {
  editing.value = row
  form.groupCode = row.groupCode
  form.groupName = row.groupName
  form.description = row.description || ''
  form.sortOrder = row.sortOrder ?? 100
  dialogVisible.value = true
}

async function submit() {
  if (!/^[A-Za-z0-9_-]{2,32}$/.test(form.groupCode)) {
    ElMessage.warning('分组编码仅支持 2~32 位字母、数字、_ -')
    return
  }
  if (!form.groupName.trim()) {
    ElMessage.warning('请填写分组名称')
    return
  }
  saving.value = true
  try {
    const payload = {
      groupCode: form.groupCode.trim(),
      groupName: form.groupName.trim(),
      description: form.description.trim(),
      sortOrder: form.sortOrder,
    }
    if (editing.value) {
      await updateUserGroup(editing.value.id, payload)
      ElMessage.success('分组已更新')
    } else {
      await createUserGroup(payload)
      ElMessage.success('分组已创建')
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function remove(row: UserGroupInfo) {
  const ok = await ElMessageBox.confirm(
    `确认删除分组「${row.groupName}」？组内 ${row.memberCount} 人的成员关系会一并移除，用户本身不受影响。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (ok === false) return
  await deleteUserGroup(row.id)
  ElMessage.success('已删除')
  await load()
}

/**
 * 用户下拉：分组成员选择器用。
 *
 * <p>后端分页 size 上限是 100（PageQuery 里硬校验，超了直接 40001「size 必须在 1~100 之间」），
 * 所以这里按 100 一页翻到底，而不是一次要 500 —— 之前一次要 500 会让整个弹窗弹红报错、成员列表也勾不出来。
 */
const USERS_PAGE_SIZE = 100
const USERS_MAX = 1000

async function ensureUsers() {
  if (userOptions.value.length) return
  userLoading.value = true
  try {
    const all: UserInfo[] = []
    for (let p = 1; p * USERS_PAGE_SIZE <= USERS_MAX + USERS_PAGE_SIZE; p += 1) {
      const res = await listUsers({ page: p, size: USERS_PAGE_SIZE })
      all.push(...res.list)
      if (res.list.length < USERS_PAGE_SIZE || all.length >= res.total) break
    }
    userOptions.value = all
  } catch {
    userOptions.value = []
  } finally {
    userLoading.value = false
  }
}

async function openMembers(row: UserGroupInfo) {
  memberTarget.value = row
  memberSubs.value = []
  batchRoles.value = []
  batchExpire.value = null
  memberVisible.value = true
  await ensureUsers()
  try {
    memberSubs.value = await listGroupMembers(row.id)
  } catch {
    memberSubs.value = []
  }
  if (canManage.value && !roleOptions.value.length) {
    try {
      roleOptions.value = (await listAssignableRoles()).filter((r) => !r.startsWith('MENU_'))
    } catch {
      roleOptions.value = []
    }
  }
}

async function saveMembers() {
  if (!memberTarget.value) return
  memberSaving.value = true
  try {
    const n = await setGroupMembers(memberTarget.value.id, memberSubs.value)
    ElMessage.success(`已保存，共 ${n} 名成员`)
    memberVisible.value = false
    await load()
  } finally {
    memberSaving.value = false
  }
}

/** 按组批量停用/启用：直接复用用户批量接口，最后一个管理员保护等约束照旧生效。 */
async function groupBatchStatus(enabled: boolean) {
  if (!memberSubs.value.length) {
    ElMessage.warning('该分组还没有成员')
    return
  }
  const verb = enabled ? '启用' : '停用'
  const ok = await ElMessageBox.confirm(
    `确认${verb}该分组全部 ${memberSubs.value.length} 名用户？`,
    `${verb}确认`,
    { type: 'warning', confirmButtonText: verb, cancelButtonText: '取消' },
  ).catch(() => false)
  if (ok === false) return
  batchBusy.value = true
  try {
    const n = await batchSetUserStatus(memberSubs.value, enabled)
    ElMessage.success(`已${verb} ${n} 名用户`)
    await load()
  } finally {
    batchBusy.value = false
  }
}

async function groupBatchRoles() {
  if (!memberSubs.value.length) {
    ElMessage.warning('该分组还没有成员')
    return
  }
  if (!batchRoles.value.length) {
    ElMessage.warning('请先选择要追加的角色')
    return
  }
  batchBusy.value = true
  try {
    const n = await batchGrantUserRoles(memberSubs.value, batchRoles.value, batchExpire.value)
    ElMessage.success(`已为 ${n} 名用户追加角色，刷新令牌后生效`)
    batchRoles.value = []
    batchExpire.value = null
    await load()
  } finally {
    batchBusy.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="tab-panel">
    <div class="tab-actions">
      <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新建分组</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <span class="hint">分组只是批量操作的选取单位，不会给成员带来任何权限。</span>
    </div>

    <el-table v-loading="loading" :data="groups" border stripe class="tab-table">
      <el-table-column prop="groupName" label="分组名称" min-width="150" />
      <el-table-column prop="groupCode" label="编码" width="140" />
      <el-table-column prop="memberCount" label="人数" width="80" />
      <el-table-column prop="description" label="说明" min-width="200" show-overflow-tooltip />
      <el-table-column prop="sortOrder" label="排序" width="80" />
      <el-table-column prop="createTime" label="创建时间" width="170" />
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openMembers(row)">成员 / 批量</el-button>
          <el-button v-if="canManage" link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="canManage" link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editing ? '编辑分组' : '新建分组'"
      width="520px"
      destroy-on-close
    >
      <el-form label-width="90px">
        <el-form-item label="分组编码">
          <el-input v-model="form.groupCode" maxlength="32" placeholder="如 ops / client-team" />
        </el-form-item>
        <el-form-item label="分组名称">
          <el-input v-model="form.groupName" maxlength="64" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="memberVisible"
      :title="`成员与批量操作 - ${memberTarget?.groupName || ''}`"
      width="720px"
      destroy-on-close
    >
      <el-select
        v-model="memberSubs"
        multiple
        filterable
        collapse-tags
        collapse-tags-tooltip
        :loading="userLoading"
        placeholder="搜索并勾选该分组的成员"
        style="width: 100%"
      >
        <el-option
          v-for="u in userOptions"
          :key="u.sub"
          :label="`${u.username}${u.displayName ? `（${u.displayName}）` : ''}${u.enabled ? '' : ' · 已停用'}`"
          :value="u.sub"
        />
      </el-select>
      <p class="hint block">共勾选 {{ memberSubs.length }} 人；保存后可用下面的按钮对这些人批量操作。</p>

      <div v-if="canManage" class="batch-row">
        <el-button :loading="batchBusy" @click="groupBatchStatus(true)">批量启用</el-button>
        <el-button :loading="batchBusy" @click="groupBatchStatus(false)">批量停用</el-button>
        <el-select v-model="batchRoles" multiple filterable placeholder="追加角色" style="width: 220px">
          <el-option v-for="r in roleOptions" :key="r" :label="r" :value="r" />
        </el-select>
        <el-date-picker
          v-model="batchExpire"
          type="datetime"
          size="default"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm:ss"
          placeholder="到期时间（留空永久）"
          clearable
          style="width: 210px"
        />
        <el-button :loading="batchBusy" @click="groupBatchRoles">批量授权角色</el-button>
      </div>

      <template #footer>
        <el-button @click="memberVisible = false">取消</el-button>
        <el-button type="primary" :loading="memberSaving" @click="saveMembers">保存成员</el-button>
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
.hint {
  color: #909399;
  font-size: 12px;
}
.block {
  margin: 10px 0;
  line-height: 1.6;
}
.batch-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding-top: 8px;
  border-top: 1px dashed #ebeef5;
}
</style>
