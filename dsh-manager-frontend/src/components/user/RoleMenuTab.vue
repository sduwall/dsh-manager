<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  listPermissions,
  pageRoles,
  setRoleMenus,
  type PermissionInfo,
  type RoleInfo,
} from '@/api/rbac'
import RoleMenusTree from '@/components/user/RoleMenusTree.vue'
import { useAuthStore } from '@/stores/auth'

/**
 * 独立的「菜单授权」页：选一个角色，直接在树上勾选。
 *
 * 不再让管理员对着 menu_code 填表：树节点显示中文菜单名，
 * 权限点标签显示中文权限名（拿不到权限列表时显示「需授权」）。
 * 勾选父菜单 = 该角色可见整棵子树；只勾子菜单 = 只放开这一个入口。
 */
const auth = useAuthStore()
const roles = ref<RoleInfo[]>([])
const rolesLoading = ref(false)
const selectedCode = ref('')
const checkedMenus = ref<string[]>([])
const saving = ref(false)
const baseline = ref<string[]>([])
const permissionNames = ref<Record<string, string>>({})

const selectedRole = computed(() => roles.value.find((r) => r.roleCode === selectedCode.value) || null)
const roleOptions = computed(() =>
  roles.value.map((r) => ({ value: r.roleCode, label: r.roleName, code: r.roleCode })),
)
const selectedCount = computed(() => checkedMenus.value.length)

async function loadRoles() {
  rolesLoading.value = true
  try {
    const res = await pageRoles({ page: 1, size: 100 })
    roles.value = res.list
    // 默认选中第一个角色，进页面就能直接操作，少一步点击
    if (!selectedCode.value && roles.value.length) {
      selectRole(roles.value[0].roleCode)
    }
  } catch {
    roles.value = []
  } finally {
    rolesLoading.value = false
  }
}

function selectRole(code: string) {
  const role = roles.value.find((r) => r.roleCode === code)
  if (!role) return
  selectedCode.value = code
  checkedMenus.value = [...(role.menus || [])]
  baseline.value = [...checkedMenus.value]
}

function reset() {
  checkedMenus.value = [...baseline.value]
}

async function save() {
  if (!selectedRole.value) return
  saving.value = true
  try {
    await setRoleMenus(selectedRole.value.roleCode, checkedMenus.value)
    selectedRole.value.menus = [...checkedMenus.value]
    baseline.value = [...checkedMenus.value]
    ElMessage.success('菜单授权已保存，用户下次刷新令牌后生效')
  } finally {
    saving.value = false
  }
}

watch(selectedCode, (code) => {
  if (!code) return
  const role = roles.value.find((r) => r.roleCode === code)
  if (role && checkedMenus.value.join('|') !== (role.menus || []).join('|')) {
    // 下拉框切换时同步右侧树（树组件监听 modelValue 会重设勾选）
    checkedMenus.value = [...(role.menus || [])]
    baseline.value = [...checkedMenus.value]
  }
})

onMounted(async () => {
  await Promise.all([
    loadRoles(),
    auth.can('permission:list')
      ? listPermissions()
          .then((items: PermissionInfo[]) => {
            permissionNames.value = Object.fromEntries(items.map((p) => [p.permissionCode, p.permissionName]))
          })
          .catch(() => {
            permissionNames.value = {}
          })
      : Promise.resolve(),
  ])
})
</script>

<template>
  <div class="menu-grant">
    <div class="mg-head">
      <div class="mg-head-text">
        <h3>菜单授权</h3>
        <p>选择角色后直接勾选左侧菜单树；父菜单代表整棵子树，子菜单代表单个入口。</p>
      </div>
      <el-button :icon="Refresh" :loading="rolesLoading" @click="loadRoles">刷新角色</el-button>
    </div>

    <div class="mg-toolbar">
      <span class="mg-label">角色</span>
      <el-select
        v-model="selectedCode"
        filterable
        placeholder="请选择角色"
        style="width: 280px"
        :loading="rolesLoading"
      >
        <el-option
          v-for="item in roleOptions"
          :key="item.value"
          :label="item.label"
          :value="item.value"
        >
          <span class="mg-role-name">{{ item.label }}</span>
          <span class="mg-role-code">{{ item.code }}</span>
        </el-option>
      </el-select>
      <span v-if="selectedRole" class="mg-count">
        已勾选 {{ selectedCount }} 项
      </span>
      <span class="mg-spacer" />
      <el-button :disabled="!selectedRole || saving" @click="reset">重置</el-button>
      <el-button
        type="primary"
        :disabled="!selectedRole"
        :loading="saving"
        @click="save"
      >
        保存授权
      </el-button>
    </div>

    <el-alert
      type="info"
      show-icon
      :closable="false"
      class="mg-alert"
      title="勾选父菜单会包含其下全部菜单；只勾选子菜单时，不会放出同级其他菜单。权限点只影响接口鉴权，菜单只影响入口可见性。"
    />

    <div v-if="roles.length" class="mg-body">
      <el-empty
        v-if="!selectedRole"
        description="请选择一个角色后再配置菜单"
        class="mg-empty"
      />
      <RoleMenusTree
        v-show="!!selectedRole"
        v-model="checkedMenus"
        :permission-names="permissionNames"
      />
    </div>
    <el-empty v-else description="还没有可配置的角色，请先在「角色管理」中创建" />
  </div>
</template>

<style scoped>
.menu-grant {
  padding: 4px 0 8px;
}
.mg-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 14px;
}
.mg-head-text h3 {
  margin: 0 0 4px;
  font-size: 16px;
  color: #303133;
}
.mg-head-text p {
  margin: 0;
  font-size: 13px;
  color: #909399;
}
.mg-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 14px 16px;
  margin-bottom: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}
.mg-label {
  font-size: 14px;
  color: #606266;
}
.mg-count {
  font-size: 13px;
  color: #909399;
}
.mg-spacer { flex: 1; }
.mg-alert {
  margin-bottom: 12px;
}
.mg-role-name { font-weight: 500; }
.mg-role-code {
  float: right;
  margin-left: 16px;
  color: #a8abb2;
  font-family: Consolas, monospace;
  font-size: 12px;
}
.mg-body {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
}
.mg-empty { padding: 40px 0; }
</style>
