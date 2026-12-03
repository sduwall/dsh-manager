<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { listMenus, type MenuInfo } from '@/api/rbac'

/**
 * 菜单树勾选组件：用于在角色管理里配置「角色 ↔ 菜单」关联。
 *
 * <p>树状继承语义（与后端 MenuService.expandVisibleMenus 一致）：
 * <ul>
 *   <li>勾选父菜单 ⇒ 该角色可见父菜单及其<b>全部后代菜单</b>；</li>
 *   <li>只勾选子菜单 ⇒ 仅可见该子菜单，<b>看不到同级其他菜单</b>。</li>
 * </ul>
 * 这里用 el-tree 的父子联动（check-strictly=false）表达：有权限点的叶子菜单
 * 勾一个就单独授权一个；分组节点勾选会带上其下全部菜单。
 */
const props = defineProps<{
  /** 已直接关联的菜单编码 */
  modelValue: string[]
  disabled?: boolean
  /** 权限点编码 → 中文名称；用于把树上的英文权限码显示成可读中文 */
  permissionNames?: Record<string, string>
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string[]]
}>()

const menus = ref<MenuInfo[]>([])
const loading = ref(false)

/** 分组 → 其下菜单，用于 el-tree 的树形结构。 */
interface MenuTreeNode {
  code: string
  label: string
  /** 是否分组（无路由、无权限点） */
  group: boolean
  permissionCode: string | null
  /** 勾了菜单仍要单独功能授权的权限点 */
  extraPermissionCodes: string[]
  routePath: string | null
  children: MenuTreeNode[]
}

const treeData = computed<MenuTreeNode[]>(() => {
  const byParent = new Map<string, MenuInfo[]>()
  for (const menu of menus.value) {
    const key = menu.parentCode ?? ''
    const list = byParent.get(key) ?? []
    list.push(menu)
    byParent.set(key, list)
  }
  const build = (parentKey: string): MenuTreeNode[] =>
    (byParent.get(parentKey) ?? []).map((menu) => ({
      code: menu.menuCode,
      label: menu.menuName,
      group: !menu.routePath,
      permissionCode: menu.permissionCode,
      extraPermissionCodes: menu.extraPermissionCodes ?? [],
      routePath: menu.routePath,
      children: build(menu.menuCode),
    }))
  return build('')
})

/** el-tree 的 props 映射：children 字段名与默认不同，需显式指定。 */
const treeProps = { children: 'children', label: 'label' }

const treeRef = ref<{
  getCheckedKeys: (leafOnly?: boolean) => string[]
  setCheckedKeys: (keys: string[]) => void
} | null>(null)

/** 已勾选的菜单编码（含父子联动带出的子节点）。 */
const checkedKeys = computed(() => treeRef.value?.getCheckedKeys(false) ?? [])

watch(
  () => props.modelValue,
  (value) => {
    // 外部值变化时重置勾选：el-tree 的父子联动状态需整体重设。
    treeRef.value?.setCheckedKeys(value ?? [])
  },
  { immediate: true, deep: true },
)

function onCheck() {
  emit('update:modelValue', checkedKeys.value)
}

/** 优先显示权限点中文名；拿不到权限列表时也至少不把英文编码暴露在树上。 */
function permissionLabel(code: string): string {
  return props.permissionNames?.[code] || '需功能权限'
}

onMounted(async () => {
  loading.value = true
  try {
    menus.value = await listMenus()
    treeRef.value?.setCheckedKeys(props.modelValue ?? [])
  } catch {
    menus.value = []
  } finally {
    loading.value = false
  }
})

defineExpose({
  /** 当前已勾选的菜单编码（含父子联动展开的子菜单）。 */
  checkedKeys: () => checkedKeys.value,
})
</script>

<template>
  <div v-loading="loading" class="menu-tree">
    <el-alert
      type="info"
      show-icon
      :closable="false"
      title="所有菜单都要先做菜单授权（勾选）才可见。标「需功能授权」的菜单，页面里的修改/审批/删除等动作还要另外分配权限点；只标「仅需菜单授权」的，勾上即可正常使用。"
      class="tree-hint"
    />
    <el-tree
      ref="treeRef"
      :data="treeData"
      :props="treeProps"
      node-key="code"
      show-checkbox
      :disabled="disabled"
      default-expand-all
      @check="onCheck"
    >
      <template #default="{ data }">
        <span class="tree-node">
          <span class="tree-label">{{ data.label }}</span>
          <el-tag v-if="data.group" size="small" type="info" class="tree-tag">分组</el-tag>
          <template v-else>
            <el-tooltip
              content="需勾选该菜单才可见（菜单授权）"
              placement="top"
            >
              <el-tag size="small" class="tree-tag">菜单授权</el-tag>
            </el-tooltip>
            <el-tooltip
              v-if="data.extraPermissionCodes.length"
              placement="top"
            >
              <template #content>
                <div class="perm-tip">
                  <div>该菜单还需要单独做功能授权：</div>
                  <div v-for="code in data.extraPermissionCodes" :key="code">
                    · {{ permissionLabel(code) }}（{{ code }}）
                  </div>
                </div>
              </template>
              <el-tag size="small" type="warning" class="tree-tag">
                需功能授权 {{ data.extraPermissionCodes.length }} 项
              </el-tag>
            </el-tooltip>
            <el-tag v-else size="small" type="success" class="tree-tag">仅需菜单授权</el-tag>
          </template>
        </span>
      </template>
    </el-tree>
  </div>
</template>

<style scoped>
.menu-tree {
  max-height: 380px;
  overflow-y: auto;
}
.tree-hint {
  margin-bottom: 10px;
}
.tree-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.tree-tag {
  transform: scale(0.85);
}
.perm-tip {
  line-height: 1.8;
  font-size: 12px;
  max-width: 320px;
}
</style>
