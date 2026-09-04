<script setup lang="ts">
import { ref, watch } from 'vue'

const props = withDefaults(defineProps<{ modelValue?: [string, string] | null }>(), {
  modelValue: null,
})

const emit = defineEmits<{
  (e: 'update:modelValue', v: [string, string] | null): void
  (e: 'change', v: [string, string] | null): void
}>()

/** 快捷范围（小时） */
const SHORTCUTS = [
  { text: '近 1 小时', hours: 1 },
  { text: '近 24 小时', hours: 24 },
  { text: '近 7 天', hours: 24 * 7 },
]

const inner = ref<[string, string] | null>(props.modelValue)

watch(
  () => props.modelValue,
  (v) => (inner.value = v),
)

function onPick(v: [string, string] | null) {
  inner.value = v
  emit('update:modelValue', v)
  emit('change', v)
}

function applyShortcut(hours: number) {
  const end = new Date()
  const start = new Date(end.getTime() - hours * 3600 * 1000)
  const fmt = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}:${String(d.getSeconds()).padStart(2, '0')}`
  onPick([fmt(start), fmt(end)])
}
</script>

<template>
  <div class="timerange-picker">
    <el-date-picker
      v-model="inner"
      type="datetimerange"
      range-separator="至"
      start-placeholder="开始时间"
      end-placeholder="结束时间"
      value-format="YYYY-MM-DD HH:mm:ss"
      format="YYYY-MM-DD HH:mm:ss"
      :teleported="true"
      @change="onPick"
    />
    <el-button-group class="timerange-shortcuts">
      <el-button v-for="s in SHORTCUTS" :key="s.text" @click="applyShortcut(s.hours)">
        {{ s.text }}
      </el-button>
      <el-button @click="onPick(null)">清除</el-button>
    </el-button-group>
  </div>
</template>

<style scoped>
.timerange-picker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
/* 与页面筛选区查询/重置按钮统一 32px 高度 */
.timerange-shortcuts .el-button {
  padding: 8px 15px;
}
</style>
