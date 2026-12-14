<script setup lang="ts">
/**
 * 能力分析 ·「安装记录」tab。
 *
 * 数据来自 tbl_plugin_install_log / tbl_skill_install_log 的原始事件行，
 * 回答「谁、在哪台机器、什么时候、装了什么版本、从哪个仓库、花了多久、成没成」。
 *
 * 与「能力概览」的区别：概览是窗口内聚合（次数 / 成功率 / 趋势），
 * 这里是逐条流水，所以能带上单次操作的两个客户端实测值：
 * installDurationMs（安装耗时）与 registryUrl（实际命中的仓库）。
 * 旧客户端（未升级到带这两个字段的版本）上报的行为 null，界面显示「—」，
 * 语义是「当时没上报」，不是「0 毫秒」或「没有仓库」。
 */
import { onMounted, ref } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import {
  listCapabilityInstallLogs,
  listCapabilityProfiles,
  ALL_PROFILES,
  toProfileOptions,
  type InstallLogRow,
  type ProfileOption,
} from '@/api/capability'

const keyword = ref('')
/** 类型：全部 = 插件 + 技能合并按时间倒序（默认，用户通常只想知道刚装了什么） */
const typeFilter = ref<'ALL' | 'PLUGIN' | 'SKILL'>('ALL')
/** 动作：不传 = 安装 + 卸载都要 */
const actionFilter = ref<'ALL' | '1' | '0'>('ALL')
const profileFilter = ref<string>(ALL_PROFILES)
const profileOptions = ref<ProfileOption[]>(toProfileOptions([]))

/** 时间档：7/30/90 天与自定义区间二选一，口径与后端 resolveRange 一致 */
const rangeDays = ref<7 | 30 | 90 | null>(7)
const dateRange = ref<[string, string] | null>(null)

const rows = ref<InstallLogRow[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)

function fmtTime(v: string | null) {
  return v ? v.replace('T', ' ').slice(0, 19) : '—'
}

/**
 * 耗时：<1s 显示毫秒，<60s 显示秒（1 位小数），再往上显示分秒。
 * 这样「装个本地包 300ms」和「npm 拉包 42s」都能一眼看出量级差异。
 */
function fmtDuration(ms: number | null | undefined) {
  if (ms == null) return '—'
  if (ms < 1000) return `${ms} ms`
  const sec = ms / 1000
  if (sec < 60) return `${sec.toFixed(1)} s`
  const m = Math.floor(sec / 60)
  const s = Math.round(sec - m * 60)
  return `${m} 分 ${String(s).padStart(2, '0')} 秒`
}

function profileText(row: InstallLogRow) {
  return row.profile?.trim() || '未指定'
}

/** 来源：本地安装 / 目录安装；旧数据 cap_source 为空串时显示 — */
function sourceText(row: InstallLogRow) {
  const v = (row.capSource ?? '').trim().toUpperCase()
  if (v === 'LOCAL') return '本机安装'
  if (v === 'CATALOG' || v === 'MARKET') return '目录安装'
  return '—'
}

function onRange(days: 7 | 30 | 90) {
  rangeDays.value = days
  dateRange.value = null
  void load(1)
}

function onDateChange(val: [string, string] | null) {
  if (val && val.length === 2) {
    rangeDays.value = null
    void load(1)
  }
}

async function load(target = page.value) {
  loading.value = true
  try {
    const res = await listCapabilityInstallLogs({
      ...(typeFilter.value === 'ALL' ? {} : { type: typeFilter.value }),
      ...(actionFilter.value === 'ALL' ? {} : { action: Number(actionFilter.value) }),
      ...(profileFilter.value === ALL_PROFILES ? {} : { profile: profileFilter.value }),
      ...(rangeDays.value != null ? { rangeDays: rangeDays.value } : {}),
      ...(dateRange.value ? { startTime: dateRange.value[0], endTime: dateRange.value[1] } : {}),
      keyword: keyword.value.trim() || undefined,
      page: target,
      size: size.value,
    })
    rows.value = res.list ?? []
    total.value = res.total ?? 0
    page.value = res.page ?? target
  } catch {
    // 错误提示由 request.ts 统一弹出，这里只清理视图状态
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    profileOptions.value = toProfileOptions(await listCapabilityProfiles())
  } catch {
    profileOptions.value = toProfileOptions([])
  }
  await load(1)
})
</script>

<template>
  <div class="install-log">
    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="安装记录"
      class="install-log-tip"
    >
      逐条列出客户端上报的安装 / 卸载事件（插件与技能合并），含客户端实测的安装耗时与实际命中的仓库地址。时间取客户端上报的真实操作时间——断网时进本地补报队列的事件会在联网后补报，因此这里的时间可能早于入库时间。旧版本客户端未上报耗时/仓库的行显示「—」。
    </el-alert>

    <div class="install-log-toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索能力 / 包名 / 仓库 / 客户端 / 用户"
        clearable
        style="width: 280px"
        @keyup.enter="load(1)"
      />
      <el-select v-model="typeFilter" style="width: 110px" @change="load(1)">
        <el-option label="全部类型" value="ALL" />
        <el-option label="插件" value="PLUGIN" />
        <el-option label="技能" value="SKILL" />
      </el-select>
      <el-select v-model="actionFilter" style="width: 110px" @change="load(1)">
        <el-option label="全部动作" value="ALL" />
        <el-option label="安装" value="1" />
        <el-option label="卸载" value="0" />
      </el-select>
      <el-select v-model="profileFilter" placeholder="全部环境" style="width: 150px" @change="load(1)">
        <el-option v-for="o in profileOptions" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button-group>
        <el-button :type="rangeDays === 7 ? 'primary' : 'default'" @click="onRange(7)">近 7 日</el-button>
        <el-button :type="rangeDays === 30 ? 'primary' : 'default'" @click="onRange(30)">近 30 日</el-button>
        <el-button :type="rangeDays === 90 ? 'primary' : 'default'" @click="onRange(90)">近 90 日</el-button>
      </el-button-group>
      <el-date-picker
        v-model="dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        range-separator="至"
        style="width: 240px"
        @change="onDateChange"
      />
      <el-button type="primary" :icon="Search" @click="load(1)">查询</el-button>
      <el-button :icon="Refresh" @click="load(page)">刷新</el-button>
      <div class="install-log-pager">
        <el-pagination
          layout="prev, pager, next, total"
          :total="total"
          :page-size="size"
          :current-page="page"
          small
          @current-change="load"
        />
      </div>
    </div>

    <el-table
      v-loading="loading"
      :data="rows"
      empty-text="该时间范围内没有安装记录"
      :row-key="(row: InstallLogRow) => `${row.capKind}-${row.id}`"
    >
      <el-table-column label="操作时间" width="170">
        <template #default="{ row }">{{ fmtTime(row.installTime) }}</template>
      </el-table-column>
      <el-table-column label="动作" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="row.installAction === 0 ? 'warning' : 'primary'" size="small" effect="plain">
            {{ row.installAction === 0 ? '卸载' : '安装' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="能力（名称 / 编码）" min-width="220">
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
      <el-table-column label="版本" min-width="100">
        <template #default="{ row }">{{ row.capVersion || '—' }}</template>
      </el-table-column>
      <el-table-column label="来源" width="94" align="center">
        <template #default="{ row }">{{ sourceText(row) }}</template>
      </el-table-column>
      <!-- 仓库：本地包/目录安装为空；长 URL 用悬浮看全，不占列宽 -->
      <el-table-column label="仓库" min-width="200">
        <template #default="{ row }">
          <el-tooltip
            v-if="row.registryUrl"
            :content="row.registryUrl"
            placement="top"
          >
            <span class="cell-ellipsis registry-cell">{{ row.registryUrl }}</span>
          </el-tooltip>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <!-- 耗时：单次操作实测值，替代过去只能看「装没装成」的黑盒 -->
      <el-table-column label="耗时" width="100" align="right">
        <template #default="{ row }">
          <span :class="{ 'duration-slow': (row.installDurationMs ?? 0) >= 60000 }">
            {{ fmtDuration(row.installDurationMs) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="结果" width="76" align="center">
        <template #default="{ row }">
          <span :class="row.installStatus === 0 ? 'state-off' : 'state-on'">
            {{ row.installStatus === 0 ? '失败' : '成功' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="客户端" min-width="150">
        <template #default="{ row }">
          <div class="cap-cell">
            <div class="cap-name">{{ row.clientId || '—' }}</div>
            <div v-if="row.clientIp" class="cap-code">{{ row.clientIp }}</div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="用户" min-width="110">
        <template #default="{ row }">{{ row.userName || '—' }}</template>
      </el-table-column>
      <el-table-column label="环境" min-width="120">
        <template #default="{ row }">
          <el-tag
            :type="row.profile?.trim() ? 'primary' : 'info'"
            size="small"
            effect="plain"
          >{{ profileText(row) }}</el-tag>
        </template>
      </el-table-column>
      <!-- 包名放最后：排查「装的是哪个 spec」时才需要，不抢首屏注意力 -->
      <el-table-column label="安装包 / Spec" min-width="200">
        <template #default="{ row }">
          <el-tooltip v-if="row.packageSpec" :content="row.packageSpec" placement="top">
            <span class="cell-ellipsis">{{ row.packageSpec }}</span>
          </el-tooltip>
          <span v-else>—</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped>
.install-log {
  /* 主题色浮层在右下角，底部留滚动余量 */
  padding: 2px 0 96px;
}
.install-log-tip {
  margin-bottom: 14px;
}
.install-log-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}
.install-log-pager {
  margin-left: auto;
}
.cap-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.cap-name {
  color: #111827;
  word-break: break-all;
}
.cap-code {
  font-size: 12px;
  color: #6b7280;
  word-break: break-all;
}
.cell-ellipsis {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}
.registry-cell {
  color: #1d4ed8;
}
.duration-slow {
  color: #b45309;
  font-weight: 600;
}
.state-on {
  color: #15803d;
}
.state-off {
  color: #b91c1c;
}
</style>