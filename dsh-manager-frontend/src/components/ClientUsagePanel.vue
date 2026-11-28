<script setup lang="ts">
/**
 * 能力分析 ·「客户端快照」tab。
 *
 * 数据来自客户端 `/api/v1/capability/upload/used` 上报的
 * tbl_plugin_client_usage / tbl_skill_client_usage 两张快照表，
 * 回答「哪台机器、装了哪些插件与技能、什么版本、是否仍在用」。
 * 与上方的聚合指标不同口径：快照不写 install/invoke 日志，不影响次数统计。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import {
  getCapabilityClientUsage,
  listCapabilityClients,
  listCapabilityProfiles,
  ALL_PROFILES,
  toProfileOptions,
  type ClientSummary,
  type ClientUsageItem,
  type ProfileOption,
} from '@/api/capability'

const keyword = ref('')
/** 环境下拉：默认「全部」不传 profile，客户端列表与改造前完全一致 */
const profileFilter = ref<string>(ALL_PROFILES)
const profileOptions = ref<ProfileOption[]>(toProfileOptions([]))
const clients = ref<ClientSummary[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const clientsLoading = ref(false)
const selectedClient = ref<ClientSummary | null>(null)

const onlyUsed = ref(true)
const kindFilter = ref<'ALL' | 'PLUGIN' | 'SKILL'>('ALL')
const items = ref<ClientUsageItem[]>([])
const itemsLoading = ref(false)
const itemPage = ref(1)
const itemSize = 10

const filteredItems = computed(() =>
  items.value.filter((it) => kindFilter.value === 'ALL' || it.capKind === kindFilter.value),
)
/** 单客户端能力清单在前端分页，避免一次渲染上千行（后端该接口按 clientId 返回全量）。 */
const pagedItems = computed(() =>
  filteredItems.value.slice((itemPage.value - 1) * itemSize, itemPage.value * itemSize),
)

function fmtTime(v: string | null) {
  return v ? v.replace('T', ' ').slice(0, 19) : '-'
}

/** 同一台机器可能有多个 dsh 环境，行主键必须是「客户端 + 环境」复合键。 */
function clientRowKey(row: ClientSummary) {
  return `${row.clientId}|${row.profile ?? ''}`
}

interface ProfileLike { profile?: string | null }
interface UserLike { userId?: string | null; userName?: string | null }

/** 环境为空表示旧客户端 / 埋点未携带环境，统一显示为「未指定」。 */
function profileLabel(row: ProfileLike | null) {
  return row?.profile?.trim() || '未指定'
}

/** 表格单元格只显示用户名，完整 ID 放到悬浮提示里，避免长串把列撑得换行。 */
function userDisplayName(row: UserLike | null) {
  const name = row?.userName?.trim()
  return name || row?.userId?.trim() || '—'
}

/** 悬浮提示：仅在「显示名 ≠ 用户 ID」且两者都存在时展示完整身份。 */
function userTooltip(row: UserLike | null) {
  const name = row?.userName?.trim()
  const id = row?.userId?.trim()
  return name && id && name !== id ? `${name}（${id}）` : ''
}

/** 详情信息条里的用户文案：与表格列一致（用户名优先，回退用户 ID）。 */
function userLabel(row: UserLike | null) {
  return userDisplayName(row)
}

/**
 * 能力清单逐行显示环境 / 用户：优先用后端返回的行级字段，
 * 旧版 jar 未返回时回退到当前选中的客户端行（清单本就按该 clientId + profile 查询）。
 */
function usageContext(row: ClientUsageItem): ProfileLike & UserLike {
  return {
    profile: row.profile ?? selectedClient.value?.profile ?? '',
    userId: row.userId ?? selectedClient.value?.userId ?? null,
    userName: row.userName ?? selectedClient.value?.userName ?? null,
  }
}

async function loadClients(target = page.value) {
  clientsLoading.value = true
  try {
    const res = await listCapabilityClients({
      keyword: keyword.value.trim() || undefined,
      // 全部环境不传参；空串「未指定」必须原样传出
      ...(profileFilter.value === ALL_PROFILES ? {} : { profile: profileFilter.value }),
      page: target,
      size: size.value,
    })
    clients.value = res.list ?? []
    total.value = res.total ?? 0
    page.value = res.page ?? target
    // 翻页/搜索后仅保留用户已点选且仍在本页的客户端；不再默认选中第一条，
    // 详情区只在用户点击上方客户端行后展示。
    const selectedKey = selectedClient.value ? clientRowKey(selectedClient.value) : ''
    const stillThere = selectedKey
      ? clients.value.find((c) => clientRowKey(c) === selectedKey)
      : undefined
    selectedClient.value = stillThere ?? null
    if (selectedClient.value) {
      await loadUsage()
    } else {
      items.value = []
    }
  } catch {
    // 错误提示已由 request.ts 统一弹出，这里只清理视图状态。
    clients.value = []
    total.value = 0
    selectedClient.value = null
    items.value = []
  } finally {
    clientsLoading.value = false
  }
}

async function loadUsage() {
  if (!selectedClient.value) {
    items.value = []
    return
  }
  itemsLoading.value = true
  try {
    items.value = await getCapabilityClientUsage(
      selectedClient.value.clientId,
      onlyUsed.value,
      selectedClient.value.profile ?? '',
    )
    itemPage.value = 1
  } catch {
    items.value = []
  } finally {
    itemsLoading.value = false
  }
}

function selectClient(row: ClientSummary) {
  if (!row) return
  const key = clientRowKey(row)
  if (selectedClient.value && clientRowKey(selectedClient.value) === key) return
  selectedClient.value = row
  void loadUsage()
}

watch(onlyUsed, () => { void loadUsage() })
watch(kindFilter, () => { itemPage.value = 1 })
onMounted(async () => {
  try {
    profileOptions.value = toProfileOptions(await listCapabilityProfiles())
  } catch {
    profileOptions.value = toProfileOptions([])
  }
  await loadClients(1)
})
</script>

<template>
  <div class="client-usage">
    <el-alert type="info" :closable="false" show-icon title="客户端快照" class="client-usage-tip">
      这里按「客户端 + 环境」分行展示上报的能力清单：插件来自当前 Profile 的依赖，技能来自 DSH 技能目录，同时记录上报时的用户。可用「安装环境」下拉按环境筛选客户端；点击上方客户端行后展示该客户端的能力清单；切换 dsh Profile 上报互不覆盖；快照只更新「当前在用」状态，不改变安装/调用次数统计。
    </el-alert>

    <div class="client-usage-toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索客户端 ID / IP / 环境 / 用户"
        clearable
        style="width: 240px"
        @keyup.enter="loadClients(1)"
      />
      <el-select v-model="profileFilter" placeholder="全部环境" style="width: 150px" @change="loadClients(1)">
        <el-option v-for="o in profileOptions" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="loadClients(1)">查询</el-button>
      <el-button :icon="Refresh" @click="loadClients(page)">刷新</el-button>
      <div class="client-usage-pager">
        <el-pagination
          layout="prev, pager, next, total"
          :total="total"
          :page-size="size"
          :current-page="page"
          small
          @current-change="loadClients"
        />
      </div>
    </div>

    <div class="client-usage-body">
      <section class="client-list">
        <div class="client-list-head">客户端（{{ total }}）</div>
        <el-table
          v-loading="clientsLoading"
          :data="clients"
          highlight-current-row
          :row-key="clientRowKey"
          empty-text="暂无客户端快照"
          @current-change="selectClient"
        >
          <el-table-column prop="clientId" label="客户端 ID" min-width="200" />
          <el-table-column prop="clientIp" label="IP" min-width="130" />
          <!-- 环境可能是 profile@工作台码 的长组合值：加宽列、允许换行，悬浮再给完整值 -->
          <el-table-column label="环境" min-width="160">
            <template #default="{ row }">
              <el-tooltip :content="profileLabel(row)" placement="top" :disabled="!row.profile?.trim()">
                <el-tag
                  class="env-tag"
                  :type="row.profile?.trim() ? 'primary' : 'info'"
                  size="small"
                  effect="plain"
                >
                  {{ profileLabel(row) }}
                </el-tag>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="用户" min-width="150">
            <template #default="{ row }">
              <el-tooltip :content="userTooltip(row)" placement="top" :disabled="!userTooltip(row)">
                <span class="cell-wrap" :class="{ 'has-user-tip': !!userTooltip(row) }">{{ userDisplayName(row) }}</span>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column prop="usedCount" label="在用能力" width="100" align="center" />
          <el-table-column prop="calledCount" label="调用中" width="100" align="center" />
          <el-table-column label="最近活跃" width="180">
            <template #default="{ row }">{{ fmtTime(row.lastActiveTime) }}</template>
          </el-table-column>
        </el-table>
      </section>

      <section v-if="selectedClient" class="client-detail">
        <!-- 详情信息条：当前选中客户端的身份与环境（客户端 ID / IP / 环境 / 用户）。
             下方能力清单是「按 clientId + profile」查出来的，缺少这条信息时
             用户无法确认自己正在看哪个环境、哪个用户的清单。 -->
        <div class="client-detail-info">
          <div class="client-detail-info-item">
            <span class="client-detail-info-label">客户端 ID</span>
            <span class="client-detail-info-value">{{ selectedClient.clientId }}</span>
          </div>
          <div class="client-detail-info-item">
            <span class="client-detail-info-label">IP</span>
            <span class="client-detail-info-value">{{ selectedClient.clientIp || '—' }}</span>
          </div>
          <div class="client-detail-info-item">
            <span class="client-detail-info-label">环境</span>
            <span class="client-detail-info-value">{{ profileLabel(selectedClient) }}</span>
          </div>
          <div class="client-detail-info-item">
            <span class="client-detail-info-label">用户</span>
            <el-tooltip :content="userTooltip(selectedClient)" placement="top" :disabled="!userTooltip(selectedClient)">
              <span class="client-detail-info-value">{{ userLabel(selectedClient) }}</span>
            </el-tooltip>
          </div>
        </div>

        <div class="client-detail-actions">
          <span class="client-detail-actions-label">能力清单（{{ filteredItems.length }}）</span>
          <div class="client-detail-actions-right">
            <el-select v-model="kindFilter" style="width: 128px">
              <el-option label="全部类型" value="ALL" />
              <el-option label="插件" value="PLUGIN" />
              <el-option label="技能" value="SKILL" />
            </el-select>
            <el-switch v-model="onlyUsed" active-text="仅看在用" />
            <el-button :icon="Refresh" @click="loadUsage">刷新清单</el-button>
          </div>
        </div>

        <el-table v-loading="itemsLoading" :data="pagedItems" empty-text="该客户端暂无能力快照">
          <!-- 名称与编码绝大多数相同，合并成一列并允许换行，长包名完整可见 -->
          <el-table-column label="能力（名称 / 编码）" min-width="210">
            <template #default="{ row }">
              <div class="cap-cell">
                <div class="cap-name">{{ row.capName || row.capCode }}</div>
                <div v-if="row.capName && row.capName !== row.capCode" class="cap-code">{{ row.capCode }}</div>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="76" align="center">
            <template #default="{ row }">
              <el-tag :type="row.capKind === 'SKILL' ? 'success' : 'primary'" size="small" effect="plain">
                {{ row.capKind === 'SKILL' ? '技能' : '插件' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="版本" min-width="90">
            <template #default="{ row }">{{ row.capVersion || '—' }}</template>
          </el-table-column>
          <!-- 逐行带出快照所属环境与上报用户，便于多客户端信息区分 -->
          <el-table-column label="环境" min-width="140">
            <template #default="{ row }">
              <el-tooltip
                :content="profileLabel(usageContext(row))"
                placement="top"
                :disabled="!usageContext(row).profile?.trim()"
              >
                <el-tag
                  class="env-tag"
                  :type="usageContext(row).profile?.trim() ? 'primary' : 'info'"
                  size="small"
                  effect="plain"
                >
                  {{ profileLabel(usageContext(row)) }}
                </el-tag>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="用户" min-width="140">
            <template #default="{ row }">
              <el-tooltip :content="userTooltip(usageContext(row))" placement="top" :disabled="!userTooltip(usageContext(row))">
                <span class="cell-wrap" :class="{ 'has-user-tip': !!userTooltip(usageContext(row)) }">{{ userDisplayName(usageContext(row)) }}</span>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="在用" width="66" align="center">
            <template #default="{ row }">
              <span :class="row.isUsed ? 'state-on' : 'state-off'">{{ row.isUsed ? '是' : '否' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="调用中" width="70" align="center">
            <template #default="{ row }">
              <span :class="row.isCalled ? 'state-on' : 'state-off'">{{ row.isCalled ? '是' : '否' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="最近活跃" width="160">
            <template #default="{ row }">{{ fmtTime(row.lastActiveTime) }}</template>
          </el-table-column>
        </el-table>

        <div class="client-detail-pager">
          <el-pagination
            layout="prev, pager, next, total"
            :total="filteredItems.length"
            :page-size="itemSize"
            :current-page="itemPage"
            small
            @current-change="(p: number) => (itemPage = p)"
          />
        </div>
      </section>
      <div v-else class="client-detail-empty">
        <el-empty description="请从上方列表点击客户端，查看该客户端的能力清单" :image-size="72" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.client-usage {
  /* 右下角有固定的主题色调节器浮层，底部留滚动余量，让能力清单尾部能滚离浮层完整可见 */
  padding: 2px 0 96px;
}
.client-usage-tip {
  margin-bottom: 14px;
}
.client-usage-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}
.client-usage-pager {
  margin-left: auto;
}
/* 上下两区：客户端列表与能力清单各占满整行，避免右侧表格被压到 400px 后列列截断 */
.client-usage-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.client-list,
.client-detail {
  width: 100%;
  min-width: 0;
}
.client-list-head {
  display: flex;
  align-items: center;
  min-height: 32px;
  margin-bottom: 10px;
  font-weight: 600;
  color: #374151;
}
/* 未选中客户端时的占位区 */
.client-detail-empty {
  display: flex;
  justify-content: center;
  padding: 8px 0 24px;
}
/* 详情信息条：当前选中客户端的身份与环境，横向排列、窄屏可换行 */
.client-detail-info {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 28px;
  padding: 10px 12px;
  margin-bottom: 12px;
  background: #f7f8fa;
  border: 1px solid #ebeef5;
  border-radius: 4px;
}
.client-detail-info-item {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.client-detail-info-label {
  color: #909399;
  font-size: 12px;
  white-space: nowrap;
}
.client-detail-info-value {
  color: #303133;
  font-size: 13px;
  word-break: break-all;
}
/* 操作条单独一行；窄屏时允许换行不重叠 */
.client-detail-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  min-height: 32px;
  margin-bottom: 10px;
}
.client-detail-actions-label {
  font-weight: 600;
  color: #374151;
}
.client-detail-actions-right {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
/* 能力名称/编码允许换行，长 scoped 包名不再被 show-overflow-tooltip 截断 */
.cap-cell {
  min-width: 0;
  padding: 4px 0;
}
.cap-name {
  color: #111827;
  font-weight: 500;
  line-height: 1.45;
  white-space: normal;
  word-break: break-all;
}
.cap-code {
  margin-top: 2px;
  color: #6b7280;
  font-size: 12px;
  line-height: 1.45;
  white-space: normal;
  word-break: break-all;
}
/* 环境可能是 profile@工作台码 的长组合值：覆盖 el-tag 默认的 nowrap，完整展示。 */
.env-tag {
  max-width: 100%;
  height: auto;
  min-height: 24px;
  padding: 3px 8px;
  white-space: normal;
  word-break: break-all;
  line-height: 1.35;
  text-align: left;
}
.env-tag :deep(.el-tag__content) {
  white-space: normal;
  word-break: break-all;
  line-height: 1.35;
}
/* 长标识（客户端 ID / 用户名）允许换行，不被省略号硬截断 */
.cell-wrap {
  display: inline-block;
  max-width: 100%;
  white-space: normal;
  word-break: break-all;
  line-height: 1.45;
}
.has-user-tip {
  cursor: help;
}
.client-detail-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.state-on {
  color: #16a34a;
  font-weight: 600;
}
.state-off {
  color: #9ca3af;
}
</style>
