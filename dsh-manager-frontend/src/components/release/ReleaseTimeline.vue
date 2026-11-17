<script setup lang="ts">
/**
 * 版本时间线（设置 - 版本情况）。
 *
 * - 按版本倒序展示，最新版本带「最新」徽标，近期发布带 NEW
 * - 更新内容按 新增功能 / 修复 / 其他变动 三类分组渲染（Markdown → 格式化内容）
 * - 内容优先用服务端分节；缺失时用前端解析兜底；再缺失回落服务端净化的 contentHtml
 */
import { computed, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import type { ReleaseNote } from '@/types/api'
import { parseReleaseSections, renderInline, type ParsedSection } from '@/utils/markdown'

const props = defineProps<{ list: ReleaseNote[] }>()

const auth = useAuthStore()
/** 普通用户只读；编辑/发布/下线/删除需 release:record:manage。 */
const canManage = computed(() => auth.can('release:record:manage'))

const emit = defineEmits<{
  (e: 'edit', release: ReleaseNote): void
  (e: 'publish', release: ReleaseNote): void
  (e: 'offline', release: ReleaseNote): void
  (e: 'delete', release: ReleaseNote): void
}>()

/** 分节配色：新增=蓝 / 修复=绿 / 其他=橙 */
const SECTION_STYLE: Record<string, { label: string; color: string; bg: string }> = {
  FEATURE: { label: '新增功能', color: '#2f6cff', bg: '#eaf1ff' },
  FIX: { label: '修复', color: '#67c23a', bg: '#edf9e8' },
  OTHER: { label: '其他变动', color: '#e6a23c', bg: '#fdf3e6' },
}

/** 展开的版本 ID；默认展开最新一条 */
const expanded = ref<number[]>([])

watch(
  () => props.list,
  (list) => {
    expanded.value = list.length > 0 ? [list[0].id] : []
  },
  { immediate: true },
)

function isExpanded(id: number): boolean {
  return expanded.value.includes(id)
}

function toggle(id: number): void {
  const index = expanded.value.indexOf(id)
  if (index >= 0) expanded.value.splice(index, 1)
  else expanded.value.push(id)
}

function sectionsOf(release: ReleaseNote): ParsedSection[] {
  if (release.sections && release.sections.length > 0) {
    return release.sections as ParsedSection[]
  }
  return parseReleaseSections(release.contentMd)
}

function displayDate(release: ReleaseNote): string {
  return release.releaseDate ?? release.publishTime?.slice(0, 10) ?? '-'
}
</script>

<template>
  <el-timeline v-if="list.length > 0" class="release-timeline">
    <el-timeline-item v-for="release in list" :key="release.id" :timestamp="displayDate(release)"
                      placement="top" :color="release.latest ? '#2f6cff' : '#c0c4cc'"
                      :hollow="!release.latest">
      <div class="version-card" :class="{ 'is-latest': release.latest }">
        <div class="version-head">
          <span class="version-no">v{{ release.version }}</span>
          <span v-if="release.title" class="version-title">{{ release.title }}</span>
          <el-tag v-if="release.latest" type="primary" size="small" effect="dark">最新</el-tag>
          <el-tag v-if="release.newFlag" type="danger" size="small" effect="plain">NEW</el-tag>
          <el-tag v-if="release.status === 'DRAFT'" type="info" size="small" effect="plain">草稿</el-tag>
          <el-tag v-if="release.status === 'OFFLINE'" type="info" size="small" effect="plain">已下线</el-tag>

          <div class="version-actions">
            <template v-if="canManage">
              <el-button link type="primary" @click="emit('edit', release)">编辑</el-button>
              <el-button v-if="release.status === 'PUBLISHED'" link type="warning"
                         @click="emit('offline', release)">下线</el-button>
              <el-button v-else link type="success" @click="emit('publish', release)">发布</el-button>
              <el-button link type="danger" @click="emit('delete', release)">删除</el-button>
            </template>
            <el-button link @click="toggle(release.id)">{{ isExpanded(release.id) ? '收起' : '展开' }}</el-button>
          </div>
        </div>

        <div v-show="isExpanded(release.id)" class="version-body">
          <template v-if="sectionsOf(release).length > 0">
            <div v-for="section in sectionsOf(release)" :key="section.key" class="section">
              <span class="section-tag" :style="{ color: SECTION_STYLE[section.key].color, background: SECTION_STYLE[section.key].bg }">
                {{ section.label }}
              </span>
              <ul class="section-list">
                <li v-for="(item, index) in section.items" :key="index" v-html="renderInline(item)" />
              </ul>
            </div>
          </template>
          <div v-else-if="release.contentHtml" class="section-html" v-html="release.contentHtml" />
          <div v-else class="section-empty">暂无更新内容</div>
        </div>
      </div>
    </el-timeline-item>
  </el-timeline>
</template>

<style scoped>
.release-timeline {
  padding-left: 4px;
}
.version-card {
  padding: 12px 14px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fff;
}
.version-card.is-latest {
  border-color: #b9cdff;
  box-shadow: 0 2px 10px rgba(47, 108, 255, 0.08);
}
.version-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.version-no {
  font-size: 15px;
  font-weight: 700;
  color: #1f2a44;
}
.version-title {
  color: #606266;
  font-size: 13px;
}
.version-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 2px;
}
.version-body {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed #ebeef5;
}
.section {
  margin-bottom: 10px;
}
.section-tag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 600;
}
.section-list {
  margin: 6px 0 0;
  padding-left: 20px;
  color: #303133;
  font-size: 13px;
  line-height: 1.9;
}
.section-html {
  color: #303133;
  font-size: 13px;
  line-height: 1.9;
}
.section-empty {
  color: #c0c4cc;
  font-size: 12px;
}
</style>
