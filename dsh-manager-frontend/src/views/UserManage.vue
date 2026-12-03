<script setup lang="ts">
import { computed, ref, watch, type Component } from 'vue'
import { useAuthStore } from '@/stores/auth'
import UserListTab from '@/components/user/UserListTab.vue'
import UserGroupTab from '@/components/user/UserGroupTab.vue'
import RoleTab from '@/components/user/RoleTab.vue'
import RoleMenuTab from '@/components/user/RoleMenuTab.vue'
import PermissionTab from '@/components/user/PermissionTab.vue'
import ProfileTab from '@/components/user/ProfileTab.vue'

/**
 * 用户与权限管理中心：四个 tab 均由权限点控制可见性。
 * 服务端仍会独立校验每个接口，前端显隐只是体验层。
 */
const auth = useAuthStore()

interface TabDef {
  name: string
  label: string
  show: boolean
  comp: Component
}

const tabs = computed<TabDef[]>(() =>
  [
    { name: 'users', label: '用户管理', show: auth.can('user:list'), comp: UserListTab },
    { name: 'groups', label: '人员分组', show: auth.can('user:list'), comp: UserGroupTab },
    { name: 'roles', label: '角色管理', show: auth.can('role:list'), comp: RoleTab },
    {
      name: 'role-menus',
      label: '菜单授权',
      show: auth.can('role:list') && auth.can('role:manage'),
      comp: RoleMenuTab,
    },
    { name: 'permissions', label: '权限管理', show: auth.can('permission:list'), comp: PermissionTab },
    { name: 'profile', label: '个人资料', show: auth.can('user:read:self'), comp: ProfileTab },
  ].filter((t) => t.show),
)

const active = ref(tabs.value[0]?.name ?? 'profile')

// 权限在刷新令牌后可能变化，避免 active 指向已不可见的 tab。
watch(tabs, (next) => {
  if (!next.some((t) => t.name === active.value)) active.value = next[0]?.name ?? 'profile'
})
</script>

<template>
  <div class="user-manage">
    <div class="um-header">
      <h2 class="um-title">用户与权限</h2>
      <p class="um-sub">按权限点控制访问：管理用户、分配角色与权限，或在个人资料页维护自己的信息。</p>
    </div>
    <el-tabs v-if="tabs.length" v-model="active" type="border-card" class="user-manage-tabs">
      <el-tab-pane v-for="t in tabs" :key="t.name" :name="t.name" :label="t.label">
        <component :is="t.comp" />
      </el-tab-pane>
    </el-tabs>
    <el-empty v-else description="当前账号没有任何可访问的管理权限" class="user-empty" />
  </div>
</template>

<style scoped>
.user-manage {
  padding: 16px;
}
.um-header {
  margin-bottom: 16px;
}
.um-title {
  margin: 0 0 6px;
  font-size: 20px;
  font-weight: 600;
  color: #303133;
}
.um-sub {
  margin: 0;
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
}
.user-manage-tabs {
  border-radius: 8px;
}
/* 四周留白，避免工具栏/表格贴着 tab 边框；与 TrackConfig / RateLimitConfig 页一致。 */
.user-manage-tabs :deep(.el-tabs__content) {
  padding: 16px;
}
.user-empty {
  padding: 48px 0;
}
</style>
