<script setup lang="ts">
/**
 * 顶栏全局搜索：跨用户/插件/配方/工作台/模型/反馈/公告/工单。
 *
 * 后端按模块权限裁剪，没有权限的模块不会出现在结果里，所以这里不做二次过滤。
 * 输入 300ms 防抖、至少 2 个字符（一个字的命中太宽，反而慢）。
 */
import { onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { globalSearch, type SearchGroup } from '@/api/search'

const router = useRouter()
const keyword = ref('')
const open = ref(false)
const loading = ref(false)
const groups = ref<SearchGroup[]>([])
let timer: number | null = null
let seq = 0

function onInput(value: string) {
  keyword.value = value
  if (timer !== null) {
    window.clearTimeout(timer)
  }
  const q = value.trim()
  if (q.length < 2) {
    groups.value = []
    open.value = false
    return
  }
  timer = window.setTimeout(() => void run(q), 300)
}

async function run(q: string) {
  const current = ++seq
  loading.value = true
  try {
    const res = await globalSearch(q)
    if (current !== seq) {
      return
    }
    groups.value = res.groups
    open.value = true
  } catch {
    groups.value = []
  } finally {
    if (current === seq) {
      loading.value = false
    }
  }
}

function go(path: string) {
  open.value = false
  keyword.value = ''
  groups.value = []
  void router.push(path)
}

onUnmounted(() => {
  if (timer !== null) {
    window.clearTimeout(timer)
  }
})
</script>

<template>
  <div class="global-search">
    <el-input
      :model-value="keyword"
      size="small"
      placeholder="搜索用户 / 插件 / 配方 / 工单…"
      clearable
      class="search-input"
      @input="onInput"
      @focus="open = groups.length > 0"
    >
      <template #prefix>
        <el-icon><Search /></el-icon>
      </template>
    </el-input>

    <div v-if="open" class="panel" v-loading="loading">
      <div v-if="!groups.length" class="empty">没有匹配结果</div>
      <div v-for="group in groups" :key="group.key" class="group">
        <div class="group-label">{{ group.label }}</div>
        <button v-for="item in group.items" :key="group.key + item.id" class="item" @click="go(item.path)">
          <span class="item-title">{{ item.title }}</span>
          <span v-if="item.subtitle" class="item-sub">{{ item.subtitle }}</span>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.global-search {
  position: relative;
}
.search-input {
  width: 240px;
}
.panel {
  position: absolute;
  top: 34px;
  left: 0;
  width: 360px;
  max-height: 420px;
  overflow: auto;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.08);
  padding: 6px;
  z-index: 3000;
}
.empty {
  padding: 18px 12px;
  color: #909399;
  font-size: 13px;
  text-align: center;
}
.group-label {
  padding: 6px 8px 2px;
  font-size: 11px;
  color: #a8abb2;
}
.item {
  display: flex;
  align-items: baseline;
  gap: 8px;
  width: 100%;
  padding: 6px 8px;
  border: none;
  background: transparent;
  border-radius: 4px;
  cursor: pointer;
  text-align: left;
}
.item:hover {
  background: #f5f7fa;
}
.item-title {
  font-size: 13px;
  color: #303133;
}
.item-sub {
  font-size: 11px;
  color: #909399;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
