<script setup lang="ts">
/**
 * 本地插件/技能（客户端本地安装）管理页。
 *
 * 客户端把用户在本机装的插件/技能作为新类型（LOCAL_*）上报，安装包默认上传到
 * 管控端存储、默认不共享。这里做两件事：看全量、配共享。
 *
 * 共享语义是「给谁 + 在哪」同时命中：
 *   - 给谁：客户端（MAC）/ 用户（sub 或用户名）/ 用户组 / 角色；
 *   - 在哪：某个 profile 或某个工作台。
 * 只命中一头不算共享，避免「共享给某人」被理解成「他在哪都能用」。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  deleteLocalCapability,
  listLocalCapabilities,
  saveLocalCapabilityShares,
  type LocalCapabilityItem,
  type LocalCapabilityShare,
  type ShareSubjectType,
  type ShareTargetType,
} from '@/api/localCapability'

const loading = ref(false)
const rows = ref<LocalCapabilityItem[]>([])
const filter = reactive<{ capType: string; keyword: string }>({ capType: '', keyword: '' })

async function load() {
  loading.value = true
  try {
    rows.value = await listLocalCapabilities(filter.capType, filter.keyword)
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void load()
})

function resetFilter() {
  filter.capType = ''
  filter.keyword = ''
  void load()
}

// ===== 共享配置 =====
const shareVisible = ref(false)
const shareSaving = ref(false)
const editing = ref<LocalCapabilityItem | null>(null)
const draftShares = ref<LocalCapabilityShare[]>([])

const subjectOptions: Array<{ label: string; value: ShareSubjectType; hint: string }> = [
  { label: '客户端', value: 'CLIENT', hint: '客户端标识（MAC 或 dev- 设备 ID）' },
  { label: '用户', value: 'USER', hint: '用户 sub 或用户名' },
  { label: '用户组', value: 'GROUP', hint: '分组编码，如 dev-team' },
  { label: '角色', value: 'ROLE', hint: '角色编码，如 RESOURCE_MANAGER' },
]

const targetOptions: Array<{ label: string; value: ShareTargetType; hint: string }> = [
  { label: 'Profile', value: 'PROFILE', hint: 'dsh profile 名，如 default' },
  { label: '工作台', value: 'WORKSPACE', hint: '工作台编码' },
]

const shareSummary = computed(() => {
  if (!editing.value) return ''
  if (editing.value.shareScope !== 'SHARED' || draftShares.value.length === 0) return '未共享（仅上传者本机可用）'
  return `已共享 ${draftShares.value.length} 个目标`
})

function openShare(row: LocalCapabilityItem) {
  editing.value = row
  draftShares.value = row.shares.map((s) => ({ ...s }))
  shareVisible.value = true
}

function addShare() {
  draftShares.value.push({ subjectType: 'USER', subjectValue: '', targetType: 'PROFILE', targetCode: '' })
}

function removeShare(index: number) {
  draftShares.value.splice(index, 1)
}

async function saveShares() {
  if (!editing.value) return
  // 前端先挡一道空值：脏行交给后端会整单失败，用户不知道是哪一行
  const dirty = draftShares.value.find(
    (s) => !s.subjectValue.trim() || !s.targetCode.trim(),
  )
  if (dirty) {
    ElMessage.warning('每一项共享都要同时填「共享给谁」和「目标编码」')
    return
  }
  shareSaving.value = true
  try {
    const saved = await saveLocalCapabilityShares(editing.value.capUid, draftShares.value)
    ElMessage.success(saved.shareScope === 'SHARED' ? '共享已更新' : '已收回共享，恢复为私有')
    shareVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    shareSaving.value = false
  }
}

async function removeRecord(row: LocalCapabilityItem) {
  try {
    await ElMessageBox.confirm(
      `删除「${row.capName}」后，管控端存储的安装包一并清理，已共享出去的客户端将无法再下载。确定删除？`,
      '删除本地能力',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await deleteLocalCapability(row.capUid)
    ElMessage.success('已删除')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

function formatSize(bytes: number): string {
  if (!bytes || bytes <= 0) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`
}

function subjectLabel(type: ShareSubjectType): string {
  return subjectOptions.find((o) => o.value === type)?.label ?? type
}

function targetLabel(type: ShareTargetType): string {
  return targetOptions.find((o) => o.value === type)?.label ?? type
}
</script>

<template>
  <el-card shadow="never">
    <div class="toolbar">
      <el-select v-model="filter.capType" placeholder="全部类型" clearable style="width: 140px">
        <el-option label="插件" value="PLUGIN" />
        <el-option label="技能" value="SKILL" />
      </el-select>
      <el-input
        v-model="filter.keyword"
        placeholder="按名称 / 上传者搜索"
        clearable
        style="width: 260px"
        @keyup.enter="load"
      />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button @click="resetFilter">重置</el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="这里的条目来自用户在本机自己装的插件/技能。默认私有、仅上传者本机可用；配置共享后，被共享方在指定 profile / 工作台里可以下载安装，安装来源仍记为「本地」。"
      class="hint-alert"
    />

    <el-table :data="rows" v-loading="loading" border stripe style="width: 100%">
      <el-table-column label="类型" width="80">
        <template #default="{ row }">
          <el-tag :type="row.capType === 'SKILL' ? 'success' : 'primary'" effect="plain">
            {{ row.capType === 'SKILL' ? '技能' : '插件' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="capName" label="名称" min-width="180" show-overflow-tooltip />
      <el-table-column prop="capVersion" label="版本" width="110" />
      <el-table-column prop="ownerName" label="上传者" width="140" show-overflow-tooltip />
      <el-table-column prop="ownerClientId" label="来源客户端" width="150" show-overflow-tooltip />
      <el-table-column label="大小" width="100">
        <template #default="{ row }">{{ formatSize(row.sizeBytes) }}</template>
      </el-table-column>
      <el-table-column label="共享" min-width="220">
        <template #default="{ row }">
          <el-tag v-if="row.shareScope !== 'SHARED'" type="info" effect="plain">私有</el-tag>
          <template v-else>
            <el-tag
              v-for="(s, i) in row.shares"
              :key="i"
              size="small"
              class="share-tag"
            >
              {{ subjectLabel(s.subjectType) }}·{{ s.subjectValue }} → {{ targetLabel(s.targetType) }}·{{ s.targetCode }}
            </el-tag>
          </template>
        </template>
      </el-table-column>
      <el-table-column prop="createTime" label="上传时间" width="170" />
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openShare(row)">共享配置</el-button>
          <el-button link type="danger" @click="removeRecord(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>暂无本地上传的插件或技能</template>
    </el-table>
  </el-card>

  <el-dialog v-model="shareVisible" title="共享配置" width="820px" destroy-on-close>
    <div v-if="editing" class="share-head">
      <div>
        <b>{{ editing.capName }}</b>
        <span class="muted"> · {{ editing.capType === 'SKILL' ? '技能' : '插件' }} {{ editing.capVersion }}</span>
      </div>
      <div class="muted">{{ shareSummary }}</div>
    </div>

    <el-table :data="draftShares" border size="small">
      <el-table-column label="共享给谁" width="130">
        <template #default="{ row }">
          <el-select v-model="row.subjectType" size="small">
            <el-option v-for="o in subjectOptions" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="主体值" min-width="200">
        <template #default="{ row }">
          <el-input v-model="row.subjectValue" size="small" :placeholder="subjectOptions.find((o) => o.value === row.subjectType)?.hint" />
        </template>
      </el-table-column>
      <el-table-column label="共享到" width="120">
        <template #default="{ row }">
          <el-select v-model="row.targetType" size="small">
            <el-option v-for="o in targetOptions" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="目标编码" min-width="150">
        <template #default="{ row }">
          <el-input v-model="row.targetCode" size="small" :placeholder="targetOptions.find((o) => o.value === row.targetType)?.hint" />
        </template>
      </el-table-column>
      <el-table-column label="" width="60">
        <template #default="{ $index }">
          <el-button link type="danger" @click="removeShare($index)">移除</el-button>
        </template>
      </el-table-column>
      <template #empty>还没有共享目标，保存后仍是私有</template>
    </el-table>

    <div class="share-actions">
      <el-button @click="addShare">添加共享目标</el-button>
      <span class="muted">同一主体 + 同一目标只需一条；清空全部并保存等于收回共享。</span>
    </div>

    <template #footer>
      <el-button @click="shareVisible = false">取消</el-button>
      <el-button type="primary" :loading="shareSaving" @click="saveShares">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.hint-alert {
  margin-bottom: 12px;
}
.share-tag {
  margin: 2px 4px 2px 0;
}
.share-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 10px;
}
.share-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-top: 10px;
}
.muted {
  color: #909399;
  font-size: 12px;
}
</style>
