<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Refresh } from '@element-plus/icons-vue'
import { listExceptions } from '@/api/session'
import type { ExceptionSession } from '@/types/api'
import StatusTag from '@/components/StatusTag.vue'
import IpTag from '@/components/IpTag.vue'
import TimerangePicker from '@/components/TimerangePicker.vue'
import { formatTime, formatDuration } from '@/utils/time'
import { usePagination } from '@/composables/usePagination'

const router = useRouter()
const loading = ref(false)
const list = ref<ExceptionSession[]>([])

const range = ref<[string, string] | null>(null)
const filters = reactive({ tenantId: '', clientVersion: '' })

const { page, size, total, pageSizes, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const res = await listExceptions({
      page: p,
      size: s,
      startTime: range.value?.[0],
      endTime: range.value?.[1],
      tenantId: filters.tenantId || undefined,
      clientVersion: filters.clientVersion || undefined,
    })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
})

onMounted(() => void load())

function onSearch() {
  page.value = 1
  void load()
}

/** 重置：清空所有筛选条件（时间 + 租户 + 版本号）并重新查询 */
function onReset() {
  range.value = null
  filters.tenantId = ''
  filters.clientVersion = ''
  onSearch()
}

function goDetail(row: ExceptionSession) {
  void router.push({ name: 'session-detail', params: { clientId: row.clientId, loginTime: row.loginTime } })
}
</script>

<template>
  <div>
    <el-card class="page-card">
      <div class="filter-bar">
        <TimerangePicker v-model="range" @change="onSearch" />
        <el-input v-model="filters.tenantId" placeholder="租户ID" clearable style="width: 150px" @keyup.enter="onSearch" />
        <el-input v-model="filters.clientVersion" placeholder="版本号" clearable style="width: 130px" @keyup.enter="onSearch" />
        <el-button type="primary" :loading="loading" @click="onSearch">查询</el-button>
        <el-button :icon="Refresh" @click="onReset">重置</el-button>
      </div>
    </el-card>

    <el-card class="page-card">
      <template #header>异常会话（{{ total }}）</template>
      <el-table v-loading="loading" :data="list" border stripe @row-click="goDetail">
        <el-table-column prop="clientId" label="客户端ID" min-width="140" show-overflow-tooltip />
        <el-table-column prop="apiKey" label="API Key" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.apiKey || '-' }}</template>
        </el-table-column>
        <el-table-column prop="userId" label="用户ID" min-width="110" />
        <el-table-column prop="userName" label="用户名" min-width="110" />
        <el-table-column prop="department" label="部门" min-width="120" />
        <el-table-column label="IP" min-width="140">
          <template #default="{ row }"><IpTag :ip="row.userIp" /></template>
        </el-table-column>
        <el-table-column prop="clientVersion" label="版本" min-width="100" />
        <el-table-column label="登录时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
        </el-table-column>
        <el-table-column label="在线时长" min-width="110">
          <template #default="{ row }">{{ formatDuration(row.onlineDuration) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column label="异常摘要" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span :class="{ 'exception-text': row.exceptionInfo }">{{ row.exceptionInfo ?? '无' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="goDetail(row)">查看明细</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="pageSizes"
        layout="total, sizes, prev, pager, next"
        style="margin-top: 12px; justify-content: flex-end"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      />
    </el-card>
  </div>
</template>

<style scoped>
.exception-text {
  color: #f56c6c;
}
</style>
