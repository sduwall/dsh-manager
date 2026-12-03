<script setup lang="ts">
/**
 * 顶栏通知铃铛：未读数 + 弹层列表。
 *
 * 数据源是后端 /v1/notice/mine（不是本地缓存），因此换设备、换浏览器看到的是同一份；
 * 未读数 60s 轮询一次，页面重新获得焦点时立即刷新（切回来不用等）。
 */
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Bell } from '@element-plus/icons-vue'
import {
  getUnreadNoticeCount,
  listMyNotices,
  markAllNoticesRead,
  markNoticeRead,
  NOTICE_CATEGORY_LABELS,
  type NoticeItem,
} from '@/api/notice'

const router = useRouter()
const open = ref(false)
const loading = ref(false)
const tab = ref<'unread' | 'all'>('unread')
const unread = ref(0)
const items = ref<NoticeItem[]>([])

const visible = computed(() => items.value)

const LEVEL_COLOR: Record<string, string> = {
  INFO: '#909399',
  SUCCESS: '#67c23a',
  WARN: '#e6a23c',
  ERROR: '#f56c6c',
}

function categoryLabel(n: NoticeItem): string {
  return n.categoryLabel || NOTICE_CATEGORY_LABELS[n.category] || n.category
}

async function loadUnread() {
  try {
    unread.value = await getUnreadNoticeCount()
  } catch {
    /* 静默：顶栏角标不值得弹错误 */
  }
}

async function loadList() {
  loading.value = true
  try {
    const page = await listMyNotices({ onlyUnread: tab.value === 'unread', page: 1, size: 20 })
    items.value = page.list
  } catch {
    items.value = []
  } finally {
    loading.value = false
  }
}

/** 展开时刷新列表与未读数（trigger=click 由 popover 控制 open，这里只负责取数） */
async function onShow() {
  await Promise.all([loadList(), loadUnread()])
}

async function switchTab(next: 'unread' | 'all') {
  tab.value = next
  await loadList()
}

async function openItem(item: NoticeItem) {
  try {
    if (!item.read) {
      await markNoticeRead(item.id)
      item.read = true
      unread.value = Math.max(0, unread.value - 1)
    }
  } catch {
    /* 已读失败不阻断跳转 */
  }
  if (item.linkPath) {
    open.value = false
    void router.push(item.linkPath)
  }
}

async function readAll() {
  try {
    await markAllNoticesRead()
    unread.value = 0
    await loadList()
    ElMessage.success('已全部标记为已读')
  } catch {
    ElMessage.error('标记失败，请稍后重试')
  }
}

let timer: number | null = null
function onFocus() {
  void loadUnread()
}

onMounted(() => {
  void loadUnread()
  timer = window.setInterval(loadUnread, 60_000)
  window.addEventListener('focus', onFocus)
})

onUnmounted(() => {
  if (timer !== null) {
    window.clearInterval(timer)
  }
  window.removeEventListener('focus', onFocus)
})
</script>

<template>
  <el-popover
    v-model:visible="open"
    placement="bottom-end"
    :width="380"
    trigger="click"
    popper-class="notice-popover"
    @show="onShow"
  >
    <template #reference>
      <button class="notice-trigger" :title="`通知中心${unread > 0 ? `（${unread} 条未读）` : ''}`">
        <el-badge :value="unread" :max="99" :hidden="unread <= 0" class="notice-badge">
          <el-icon :size="17"><Bell /></el-icon>
        </el-badge>
      </button>
    </template>

    <div class="notice-head">
      <div class="tabs">
        <button :class="{ active: tab === 'unread' }" @click="switchTab('unread')">
          未读<span v-if="unread > 0" class="count">{{ unread }}</span>
        </button>
        <button :class="{ active: tab === 'all' }" @click="switchTab('all')">全部</button>
      </div>
      <el-button v-if="unread > 0" link type="primary" size="small" @click="readAll">全部已读</el-button>
    </div>

    <div v-loading="loading" class="notice-list">
      <div v-if="!visible.length" class="empty">
        {{ tab === 'unread' ? '没有未读通知' : '暂无通知' }}
      </div>
      <div
        v-for="item in visible"
        :key="item.id"
        class="notice-item"
        :class="{ unread: !item.read }"
        @click="openItem(item)"
      >
        <span class="dot" :style="{ background: LEVEL_COLOR[item.level] || '#909399' }" />
        <div class="body">
          <div class="title-row">
            <strong class="title">{{ item.title }}</strong>
            <span class="time">{{ item.createTime?.slice(5, 16) }}</span>
          </div>
          <div class="content">{{ item.content }}</div>
          <div class="meta">
            <el-tag size="small" effect="plain">{{ categoryLabel(item) }}</el-tag>
            <span v-if="item.publisherName" class="publisher">{{ item.publisherName }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="notice-foot">
      <el-button link type="primary" @click="open = false; router.push('/notices')">进入通知公告</el-button>
    </div>
  </el-popover>
</template>

<style scoped>
.notice-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #606266;
  cursor: pointer;
}
.notice-trigger:hover {
  background: #f2f3f5;
}
.notice-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 8px;
  border-bottom: 1px solid #f0f2f5;
}
.tabs {
  display: flex;
  gap: 4px;
}
.tabs button {
  border: none;
  background: transparent;
  padding: 4px 8px;
  border-radius: 4px;
  cursor: pointer;
  color: #606266;
  font-size: 13px;
}
.tabs button.active {
  background: #ecf5ff;
  color: #409eff;
  font-weight: 600;
}
.count {
  margin-left: 4px;
  color: #f56c6c;
}
.notice-list {
  max-height: 360px;
  overflow: auto;
  padding-top: 6px;
}
.empty {
  padding: 28px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}
.notice-item {
  display: flex;
  gap: 8px;
  padding: 9px 6px;
  border-radius: 6px;
  cursor: pointer;
}
.notice-item:hover {
  background: #f5f7fa;
}
.notice-item .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  margin-top: 7px;
  flex: none;
  opacity: 0.4;
}
.notice-item.unread .dot {
  opacity: 1;
}
.notice-item .body {
  flex: 1;
  min-width: 0;
}
.title-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}
.title {
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.time {
  flex: none;
  font-size: 11px;
  color: #a8abb2;
}
.content {
  margin-top: 2px;
  font-size: 12px;
  color: #606266;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.meta {
  margin-top: 4px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.publisher {
  font-size: 11px;
  color: #a8abb2;
}
.notice-foot {
  border-top: 1px solid #f0f2f5;
  padding-top: 6px;
  text-align: center;
}
</style>
