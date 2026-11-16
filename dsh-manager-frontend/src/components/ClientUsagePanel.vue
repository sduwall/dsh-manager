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

/** 详情信息条空间充足，仍保留「用户名（完整 ID）」的可追溯形式。 */
function userLabel(row: UserLike | null) {
  const tooltip = userTooltip(row)
  return tooltip || userDisplayName(row)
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
    // 翻页/搜索后尽量保留原选中项（按客户端 + 环境复合键）；不在当前页则自动选中第一条。
    const selectedKey = selectedClient.value ? clientRowKey(selectedClient.value) : ''
    const stillThere = clients.value.find((c) => clientRowKey(c) === selectedKey)
    selectedClient.value = stillThere ?? clients.value[0] ?? null
    await loadUsage()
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
      这里按「客户端 + 环境」分行展示上报的能力清单：插件来自当前 Profile 的依赖，技能来自 DSH 技能目录，同时记录上报时的用户。可用「安装环境」下拉按环境筛选客户端；切换 dsh Profile 上报互不覆盖；快照只更新「当前在用」状态，不改变安装/调用次数统计。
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
          <el-table-column label="环境" min-width="110">
            <template #default="{ row }">
              <el-tag :type="row.profile?.trim() ? 'primary' : 'info'" size="small" effect="plain">
                {{ profileLabel(row) }}
              </el-tag>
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

      <section class="client-detail">
        <!-- 客户端信息独立成行，不再与筛选控件挤在一行，避免 ID / IP 被压缩截断 -->
        <div class="client-detail-summary">
          <div class="summary-item">
            <span class="summary-label">当前客户端</span>
            <span class="summary-value mono">{{ selectedClient?.clientId ?? '—' }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">IP</span>
            <span class="summary-value mono">{{ selectedClient?.clientIp || '—' }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">环境</span>
            <span class="summary-value">{{ profileLabel(selectedClient) }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">用户</span>
            <span class="summary-value">{{ userLabel(selectedClient) }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">在用能力</span>
            <span class="summary-value">{{ selectedClient?.usedCount ?? 0 }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">最近活跃</span>
            <span class="summary-value mono">{{ fmtTime(selectedClient?.lastActiveTime ?? null) }}</span>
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
          <!-- 逐行带出快照所属环境与上报用户，不只在上方信息条里显示 -->
          <el-table-column label="环境" width="96">
            <template #default="{ row }">
              <el-tag :type="usageContext(row).profile?.trim() ? 'primary' : 'info'" size="small" effect="plain">
                {{ profileLabel(usageContext(row)) }}
              </el-tag>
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
/* 信息条单独一行：ID / IP / 在用 / 最近活跃完整展示，超长时换行而非省略 */
.client-detail-summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 28px;
  padding: 12px 16px;
  margin-bottom: 12px;
  background: #f8fafc;
  border: 1px solid #e8edf3;
  border-radius: 8px;
}
.summary-item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}
.summary-label {
  flex: none;
  color: #6b7280;
  font-size: 13px;
  white-space: nowrap;
}
.summary-value {
  color: #111827;
  font-size: 14px;
  font-weight: 600;
  word-break: break-all;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Courier New', monospace;
}
/* 操作条单独一行，与信息条分离；窄屏时允许换行不重叠 */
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
