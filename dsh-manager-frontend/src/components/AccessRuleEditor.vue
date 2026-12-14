<script setup lang="ts">
/**
 * 访问条件编辑器（插件 / 技能共用）。
 *
 * 值的双向绑定是「AccessRule JSON 字符串」：空串=不限制。上传和编辑弹窗都挂它，
 * 避免上传时只能手填 JSON、编辑时才有多条件框的体验差异。
 * 候选值只做下拉建议，仍允许手动输入任意值。
 */
import { onMounted, reactive, ref, watch } from 'vue'
import {
  parseAccessRule,
  serializeAccessRule,
  type AccessConditionType,
} from '@/api/plugin'
import { listCapabilityClients, listCapabilityTenants } from '@/api/capability'
import { listWorkspaces } from '@/api/workspace'
import { listUserGroups } from '@/api/userGroup'
import { listRoles } from '@/api/rbac'
import { listUsers } from '@/api/user'

const props = defineProps<{ modelValue: string }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const ACCESS_TYPES: AccessConditionType[] = ['USER', 'GROUP', 'ROLE', 'MAC', 'IP', 'TENANT', 'WORKSPACE']
const TYPE_LABEL: Record<AccessConditionType, string> = {
  MAC: '客户端 MAC',
  IP: '客户端 IP',
  USER: '用户',
  TENANT: '用户租户',
  WORKSPACE: '工作台',
  GROUP: '用户组',
  ROLE: '角色',
}
/** 强判定维度（USER / GROUP / ROLE）在前：日常最常用的就是「指定人 / 组 / 角色可用」。 */

const enabled = ref(false)
const logic = ref<'AND' | 'OR'>('AND')
const values = reactive<Record<AccessConditionType, string[]>>({
  MAC: [], IP: [], USER: [], TENANT: [], WORKSPACE: [], GROUP: [], ROLE: [],
})
const options = reactive<Record<AccessConditionType, string[]>>({
  MAC: [], IP: [], USER: [], TENANT: [], WORKSPACE: [], GROUP: [], ROLE: [],
})

function emptyValues(): Record<AccessConditionType, string[]> {
  return { MAC: [], IP: [], USER: [], TENANT: [], WORKSPACE: [], GROUP: [], ROLE: [] }
}

/** 从 JSON 回填编辑态；空 / 非法 JSON 按「不限制」处理（与后端 fail-open 一致）。 */
function applyFromJson(json: string) {
  const rule = parseAccessRule(json)
  const next = emptyValues()
  for (const c of rule.conditions) {
    if (!ACCESS_TYPES.includes(c.type) || !Array.isArray(c.values)) continue
    next[c.type] = c.values.filter((v) => typeof v === 'string' && v.trim() !== '')
  }
  enabled.value = ACCESS_TYPES.some((t) => next[t].length > 0)
  logic.value = rule.logic
  for (const t of ACCESS_TYPES) values[t] = next[t]
}

function currentJson(): string {
  if (!enabled.value) return ''
  const conditions = ACCESS_TYPES
    .filter((t) => values[t].length > 0)
    .map((t) => ({ type: t, values: [...values[t]] }))
  if (conditions.length === 0) return ''
  return serializeAccessRule({ logic: logic.value, conditions })
}

/** 只在上层值真的变化时回写，避免 v-model 回环。 */
function notify() {
  const next = currentJson()
  if (next !== props.modelValue) emit('update:modelValue', next)
}

watch(() => props.modelValue, (json) => {
  if (json !== currentJson()) applyFromJson(json)
})
applyFromJson(props.modelValue)

async function loadOptions() {
  try {
    // size 上限是 100（后端 PageQuery 硬校验，超了直接 40001），要更多就翻页。
    // 之前一次要 200 会被拒，catch 一吞，MAC/IP/账号候选值就全空，看着像"没有数据"。
    const [page1, page2, tenants, workspaces, groups, roles, userPage] = await Promise.all([
      listCapabilityClients({ page: 1, size: 100 }).catch(() => null),
      listCapabilityClients({ page: 2, size: 100 }).catch(() => null),
      listCapabilityTenants().catch(() => null),
      listWorkspaces().catch(() => null),
      listUserGroups().catch(() => null),
      listRoles().catch(() => null),
      listUsers({ page: 1, size: 100 }).catch(() => null),
    ])
    const clientRows = [...(page1?.list ?? []), ...(page2?.list ?? [])]
    const macs = new Set<string>()
    const ips = new Set<string>()
    const users = new Set<string>()
    for (const c of clientRows) {
      if (c.clientMac) macs.add(c.clientMac)
      if (c.clientIp) ips.add(c.clientIp)
      if (c.userName) users.add(c.userName)
    }
    // 用户候选合并「管控端账号」与「客户端上报过的登录用户」：后者可能是未纳入账号库的历史用户。
    for (const u of userPage?.list ?? []) {
      if (u.username) users.add(u.username)
      if (u.sub) users.add(u.sub)
    }
    options.MAC = [...macs]
    options.IP = [...ips]
    options.USER = [...users]
    options.TENANT = (tenants?.list ?? []).map((t) => t.id).filter(Boolean)
    options.WORKSPACE = (workspaces ?? []).map((w) => w.workspaceCode).filter(Boolean)
    options.GROUP = (groups ?? []).map((g) => g.groupCode).filter(Boolean)
    options.ROLE = (roles ?? []).map((r) => r.roleCode).filter(Boolean)
  } catch {
    /* 候选值加载失败不阻断编辑，仍可手动输入 */
  }
}

onMounted(() => void loadOptions())
defineExpose({ refreshOptions: loadOptions })
</script>

<template>
  <div class="access-rule-editor">
    <div class="access-hint">
      默认不限制：所有客户端都可查询、安装、使用。启用后仅「满足条件的用户」可见可下载。
      同一维度多选为「或」，维度之间按下方逻辑组合。
      用户 / 用户组 / 角色按管控端登录身份判定（组关系取分组表、角色取 token），客户端无法自报；
      MAC / IP / 租户 / 工作台由客户端上报。
      <el-button link type="primary" size="small" @click="loadOptions">刷新候选</el-button>
    </div>

    <div class="access-row">
      <span class="access-label">启用条件</span>
      <el-switch v-model="enabled" @change="notify" />
    </div>

    <template v-if="enabled">
      <div class="access-row">
        <span class="access-label">维度关系</span>
        <el-radio-group v-model="logic" @change="notify">
          <el-radio value="AND">且（全部满足）</el-radio>
          <el-radio value="OR">或（任一满足）</el-radio>
        </el-radio-group>
      </div>
      <div v-for="t in ACCESS_TYPES" :key="t" class="access-row">
        <span class="access-label">{{ TYPE_LABEL[t] }}</span>
        <el-select
          v-model="values[t]"
          multiple
          filterable
          allow-create
          default-first-option
          clearable
          :reserve-keyword="false"
          :placeholder="`输入或选择${TYPE_LABEL[t]}；留空=不限制该维度`"
          class="access-select"
          @change="notify"
        >
          <el-option v-for="opt in options[t]" :key="opt" :label="opt" :value="opt" />
        </el-select>
      </div>
    </template>
  </div>
</template>

<style scoped>
.access-rule-editor {
  width: 100%;
}
.access-hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-bottom: 8px;
}
.access-row {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
  margin-bottom: 8px;
}
.access-label {
  flex: none;
  width: 100px;
  text-align: right;
  color: #606266;
  font-size: 13px;
}
.access-select {
  flex: 1;
  min-width: 0;
}
</style>
