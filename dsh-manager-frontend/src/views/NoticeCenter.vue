<script setup lang="ts">
/**
 * 通知公告（系统管理）：发布公告 / 定向通知，查看每条通知被多少人读过。
 *
 * 定向通知按「用户 sub」或「客户端 clientId」投递；全员公告所有登录用户可见。
 * 客户端联动动作（重拉目录 / 重试安装 / 重启生效）只对客户端通知有意义，
 * 但这里也保留入口，方便运维给某台机器下指令。
 */
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createNotice,
  deleteNotice,
  getNoticeReaders,
  listNotices,
  NOTICE_CATEGORY_LABELS,
  type NoticeCreatePayload,
  type NoticeItem,
  type NoticeReaders,
} from '@/api/notice'
import { listUserGroups, type UserGroupInfo } from '@/api/userGroup'
import { usePageSizeOptions } from '@/composables/usePagination'

const loading = ref(false)
const rows = ref<NoticeItem[]>([])
const total = ref(0)
const page = ref(1)
/** 每页候选行数取通用配置，默认 10 */
const pageSizes = usePageSizeOptions()
const size = ref(pageSizes.value[0] ?? 10)
const keyword = ref('')
const category = ref('ALL')

const categories = [
  { label: '全部类目', value: 'ALL' },
  ...Object.entries(NOTICE_CATEGORY_LABELS).map(([value, label]) => ({ label, value })),
]

const dialogVisible = ref(false)
const saving = ref(false)
const form = reactive<NoticeCreatePayload>({
  title: '',
  content: '',
  category: 'SYSTEM',
  level: 'INFO',
  targetType: 'ALL',
  targetKey: '',
  linkPath: '',
  clientAction: 'NONE',
  expireDays: 0,
})

function levelTag(level: string) {
  return level === 'SUCCESS' ? 'success' : level === 'WARN' ? 'warning' : level === 'ERROR' ? 'danger' : 'info'
}

/* ---------- 已读明细：谁读过 ---------- */

const readersVisible = ref(false)
const readersLoading = ref(false)
const readers = ref<NoticeReaders | null>(null)
const readersNotice = ref<NoticeItem | null>(null)

async function openReaders(row: NoticeItem) {
  readersNotice.value = row
  readersVisible.value = true
  readersLoading.value = true
  readers.value = null
  try {
    readers.value = await getNoticeReaders(row.id)
  } catch {
    /* 拦截器已提示 */
  } finally {
    readersLoading.value = false
  }
}

async function load() {
  loading.value = true
  try {
    const res = await listNotices({
      keyword: keyword.value.trim() || undefined,
      category: category.value === 'ALL' ? undefined : category.value,
      page: page.value,
      size: size.value,
    })
    rows.value = res.list
    total.value = res.total
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    title: '',
    content: '',
    category: 'SYSTEM',
    level: 'INFO',
    targetType: 'ALL',
    targetKey: '',
    linkPath: '',
    clientAction: 'NONE',
    expireDays: 0,
  })
  dialogVisible.value = true
  void loadGroups()
}

/** 分组下拉：组码是投递目标，名字给人看。 */
const groups = ref<UserGroupInfo[]>([])
const groupsLoading = ref(false)

async function loadGroups() {
  if (groups.value.length || groupsLoading.value) return
  groupsLoading.value = true
  try {
    groups.value = await listUserGroups()
  } catch {
    /* 没有 user:list 权限时拉不到，退化成手填组码 */
  } finally {
    groupsLoading.value = false
  }
}

const groupNameOf = (code: string) => groups.value.find((g) => g.groupCode === code)?.groupName || code

/** 投递范围的人话说法：该送到多少账号 / 多少台设备。 */
function pushScopeText(row: NoticeItem): string {
  if (row.targetType === 'ALL') return '全员（所有登录账号 + 所有客户端）'
  const users = row.pushUserCount ?? 0
  const clients = row.pushClientCount ?? 0
  const head = row.targetType === 'GROUP' ? `分组 ${groupNameOf(row.targetKey || '')}` : ''
  return `${head ? head + '，' : ''}${users} 个账号 / ${clients} 台设备`
}

async function submit() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  if (form.targetType !== 'ALL' && !form.targetKey?.trim()) {
    ElMessage.warning(
      form.targetType === 'GROUP' ? '请选择要投递的分组' : '定向通知需要填写用户 sub 或客户端 clientId',
    )
    return
  }
  saving.value = true
  try {
    await createNotice({ ...form, targetKey: form.targetType === 'ALL' ? '' : form.targetKey?.trim() })
    ElMessage.success('已发布')
    dialogVisible.value = false
    page.value = 1
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function remove(row: NoticeItem) {
  try {
    await ElMessageBox.confirm(`确认删除通知「${row.title}」？已读记录会一并失效。`, '删除通知', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteNotice(row.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  void load()
  // 列表里「分组 · 名称」需要组名，进页面就拉一次，别等打开弹窗才拉
  void loadGroups()
})
</script>

<template>
  <div class="page">
    <el-card shadow="never">
      <div class="toolbar">
        <el-select v-model="category" style="width: 140px" @change="page = 1; load()">
          <el-option v-for="c in categories" :key="c.value" :label="c.label" :value="c.value" />
        </el-select>
        <el-input
          v-model="keyword"
          style="width: 260px"
          placeholder="标题 / 正文关键字"
          clearable
          @keyup.enter="page = 1; load()"
        />
        <el-button type="primary" @click="page = 1; load()">查询</el-button>
        <div class="spacer" />
        <el-button type="primary" plain @click="openCreate">发布通知</el-button>
      </div>

      <el-table :data="rows" v-loading="loading" border stripe>
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column label="标题" min-width="220">
          <template #default="{ row }">
            <div class="title">{{ row.title }}</div>
            <div class="content">{{ row.content }}</div>
          </template>
        </el-table-column>
        <el-table-column label="类目" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.categoryLabel || row.category }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="级别" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="levelTag(row.level)">{{ row.level }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="范围" width="150">
          <template #default="{ row }">
            <span v-if="row.targetType === 'ALL'">全员</span>
            <el-tooltip v-else-if="row.targetType === 'GROUP'" :content="`组码 ${row.targetKey}`" placement="top">
              <span>分组 · {{ groupNameOf(row.targetKey) }}</span>
            </el-tooltip>
            <span v-else-if="row.targetType === 'USER'">用户 {{ row.targetKey }}</span>
            <span v-else>客户端 {{ row.targetKey }}</span>
          </template>
        </el-table-column>
        <el-table-column label="投递" width="150">
          <template #default="{ row }">
            <el-tooltip :content="pushScopeText(row)" placement="top">
              <span v-if="row.targetType === 'ALL'" class="hint">全员</span>
              <span v-else>{{ row.pushUserCount ?? 0 }} 账号 · {{ row.pushClientCount ?? 0 }} 台</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="已读" width="110">
          <template #default="{ row }">
            <el-tooltip content="点击查看具体哪些人 / 哪些设备读过" placement="top">
              <span class="read-cell" @click="openReaders(row)">
                <span class="read-console">{{ row.readCountConsole ?? 0 }} 人</span>
                <span class="hint"> / </span>
                <span class="read-client">{{ row.readCountClient ?? 0 }} 台</span>
              </span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="publisherName" label="发布人" width="110" />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="danger" @click="remove(row)">删除</el-button>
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
        @current-change="load"
        @size-change="page = 1; load()"
      />
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      title="发布通知"
      width="620px"
      top="6vh"
      append-to-body
      :close-on-click-modal="false"
    >
      <el-form label-width="96px">
        <el-form-item label="标题" required>
          <el-input v-model="form.title" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="正文">
          <el-input v-model="form.content" type="textarea" :rows="4" maxlength="2000" show-word-limit />
        </el-form-item>
        <el-form-item label="类目">
          <el-select v-model="form.category" style="width: 180px">
            <el-option v-for="(label, key) in NOTICE_CATEGORY_LABELS" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="级别">
          <el-radio-group v-model="form.level">
            <el-radio-button value="INFO">提示</el-radio-button>
            <el-radio-button value="SUCCESS">成功</el-radio-button>
            <el-radio-button value="WARN">警告</el-radio-button>
            <el-radio-button value="ERROR">错误</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="投递范围">
          <el-radio-group v-model="form.targetType" @change="form.targetKey = ''">
            <el-radio-button value="ALL">全员</el-radio-button>
            <el-radio-button value="USER">指定用户</el-radio-button>
            <el-radio-button value="CLIENT">指定客户端</el-radio-button>
            <el-radio-button value="GROUP">分组</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.targetType === 'GROUP'" label="目标分组">
          <el-select
            v-model="form.targetKey"
            :loading="groupsLoading"
            placeholder="选一个人员分组"
            style="width: 100%"
            filterable
          >
            <el-option
              v-for="g in groups"
              :key="g.groupCode"
              :label="`${g.groupName}（${g.memberCount} 人）`"
              :value="g.groupCode"
            />
          </el-select>
          <div class="hint small" style="margin-top: 6px">
            组内每个成员都会收到：管控端账号一条，他登录过的客户端也各收一条。
          </div>
        </el-form-item>
        <el-form-item v-else-if="form.targetType !== 'ALL'" label="目标标识">
          <el-input
            v-model="form.targetKey"
            :placeholder="form.targetType === 'USER' ? 'OIDC sub（u-xxx）' : '客户端 clientId（MAC）'"
          />
        </el-form-item>
        <el-form-item label="跳转路径">
          <el-input v-model="form.linkPath" placeholder="如 /compat-fixes，可留空" />
        </el-form-item>
        <el-form-item label="客户端动作">
          <el-select v-model="form.clientAction" style="width: 200px">
            <el-option label="无" value="NONE" />
            <el-option label="重拉目录" value="REFRESH_CATALOG" />
            <el-option label="重试安装" value="RETRY_INSTALL" />
            <el-option label="重启生效" value="REOPEN_APP" />
          </el-select>
        </el-form-item>
        <el-form-item label="有效期">
          <el-input-number v-model="form.expireDays" :min="0" :max="365" />
          <span class="hint">天，0 表示长期有效</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">发布</el-button>
      </template>
    </el-dialog>

    <!-- 已读明细：管控端看账号，客户端看设备及其使用者 -->
    <el-dialog
      v-model="readersVisible"
      :title="readersNotice ? `已读明细 · ${readersNotice.title}` : '已读明细'"
      width="820px"
      top="8vh"
      append-to-body
    >
      <div v-loading="readersLoading">
        <div v-if="readersNotice" class="hint" style="margin-bottom: 8px">
          投递范围：{{ pushScopeText(readersNotice) }}
        </div>
        <div v-if="readers" class="hint" style="margin-bottom: 12px">
          管控端 {{ readers.consoleTotal }} 个账号读过（按账号去重），
          客户端 {{ readers.clientTotal }} 台设备读过（按 clientId 去重）
        </div>

        <el-tabs v-if="readers" model-value="console">
          <el-tab-pane :label="`管控端 · ${readers.consoleTotal} 人`" name="console">
            <el-table :data="readers.consoleReaders" border stripe size="small" max-height="360">
              <el-table-column label="账号" min-width="160">
                <template #default="{ row }">
                  <div>{{ row.username || '—' }}</div>
                  <div class="mono hint small">{{ row.reader }}</div>
                </template>
              </el-table-column>
              <el-table-column label="显示名" min-width="120">
                <template #default="{ row }">{{ row.displayName || '—' }}</template>
              </el-table-column>
              <el-table-column label="阅读时间" width="180">
                <template #default="{ row }">{{ row.readTime || '—' }}</template>
              </el-table-column>
            </el-table>
            <div v-if="!readers.consoleReaders.length" class="hint small" style="margin-top: 8px">
              还没有管控端账号读过
            </div>
          </el-tab-pane>

          <el-tab-pane :label="`客户端 · ${readers.clientTotal} 台`" name="client">
            <el-table :data="readers.clientReaders" border stripe size="small" max-height="360">
              <el-table-column label="设备（clientId）" min-width="190">
                <template #default="{ row }">
                  <span class="mono">{{ row.reader }}</span>
                </template>
              </el-table-column>
              <el-table-column label="使用账号" width="140">
                <template #default="{ row }">{{ row.userName || '未上报' }}</template>
              </el-table-column>
              <el-table-column label="部门" width="130">
                <template #default="{ row }">{{ row.department || '—' }}</template>
              </el-table-column>
              <el-table-column label="IP" width="130">
                <template #default="{ row }">{{ row.ip || '—' }}</template>
              </el-table-column>
              <el-table-column label="在线" width="90">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.dshStatus === 'ONLINE' ? 'success' : 'info'">
                    {{ row.dshStatus === 'ONLINE' ? '在线' : '离线' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="阅读时间" width="180">
                <template #default="{ row }">{{ row.readTime || '—' }}</template>
              </el-table-column>
            </el-table>
            <div v-if="!readers.clientReaders.length" class="hint small" style="margin-top: 8px">
              还没有客户端读过；客户端在通知中心点开该条即回写已读
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.page {
  padding: 4px;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.spacer {
  flex: 1;
}
.title {
  font-size: 13px;
  color: #303133;
}
.content {
  font-size: 12px;
  color: #909399;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 420px;
}
.hint {
  margin-left: 8px;
  color: #909399;
  font-size: 12px;
}
/* 「已读」列：人与台分开显示，避免 0 后面看不出是哪个端 */
.read-cell {
  cursor: pointer;
  color: #409eff;
}
.read-console {
  color: #409eff;
}
.read-client {
  color: #409eff;
}
</style>
