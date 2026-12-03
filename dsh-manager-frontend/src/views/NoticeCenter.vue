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
  listNotices,
  NOTICE_CATEGORY_LABELS,
  type NoticeCreatePayload,
  type NoticeItem,
} from '@/api/notice'

const loading = ref(false)
const rows = ref<NoticeItem[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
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
}

async function submit() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  if (form.targetType !== 'ALL' && !form.targetKey?.trim()) {
    ElMessage.warning('定向通知需要填写用户 sub 或客户端 clientId')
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

onMounted(load)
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
            <span v-else-if="row.targetType === 'USER'">用户 {{ row.targetKey }}</span>
            <span v-else>客户端 {{ row.targetKey }}</span>
          </template>
        </el-table-column>
        <el-table-column label="已读" width="110">
          <template #default="{ row }">
            <el-tooltip content="管控端按账号去重（人），客户端按 clientId 去重（台）" placement="top">
              <span>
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
        :page-sizes="[10, 20, 50]"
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
          <el-radio-group v-model="form.targetType">
            <el-radio-button value="ALL">全员</el-radio-button>
            <el-radio-button value="USER">指定用户</el-radio-button>
            <el-radio-button value="CLIENT">指定客户端</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.targetType !== 'ALL'" label="目标标识">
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
.read-console {
  color: #303133;
}
.read-client {
  color: #606266;
}
</style>
