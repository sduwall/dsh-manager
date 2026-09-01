<script setup lang="ts">
/**
 * 五角星评分组件（5 档）。
 *
 * 交互：hover 逐颗点亮 → 点击锁定分数；右侧同步显示情感化文案
 * （1 很糟糕 / 2 不满意 / 3 一般般 / 4 满意 / 5 超级赞）。
 * 星形使用内联 SVG 五角星，保证各浏览器形状一致并可控填充色。
 */
import { computed, ref } from 'vue'

const props = withDefaults(defineProps<{
  modelValue: number
  readonly?: boolean
  size?: number
}>(), {
  readonly: false,
  size: 26,
})

const emit = defineEmits<{
  (e: 'update:modelValue', value: number): void
  (e: 'change', value: number): void
}>()

/** 5 档评分定义（文案为产品硬性约定） */
const LEVELS = [
  { score: 1, label: '很糟糕', color: '#f56c6c' },
  { score: 2, label: '不满意', color: '#ff8c3a' },
  { score: 3, label: '一般般', color: '#e6a23c' },
  { score: 4, label: '满意', color: '#5cb85c' },
  { score: 5, label: '超级赞', color: '#67c23a' },
]

const STARS = [1, 2, 3, 4, 5]
/** 五角星路径（24x24 视窗） */
const STAR_PATH =
  'M12 17.27 18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21 12 17.27Z'

const hovered = ref(0)

/** 当前展示分值：hover 优先，其次已选分值 */
const active = computed(() => hovered.value || props.modelValue)
const activeLevel = computed(() => LEVELS.find((item) => item.score === active.value) ?? null)
const labelText = computed(() => activeLevel.value?.label ?? '请为本次体验打分')
const labelColor = computed(() => activeLevel.value?.color ?? '#909399')

function isLit(score: number): boolean {
  return score <= active.value
}

function onEnter(score: number): void {
  if (props.readonly) return
  hovered.value = score
}

function onLeave(): void {
  hovered.value = 0
}

function select(score: number): void {
  if (props.readonly) return
  emit('update:modelValue', score)
  emit('change', score)
}
</script>

<template>
  <div class="star-rating" role="radiogroup" aria-label="体验评分">
    <div class="star-row" @mouseleave="onLeave">
      <button
        v-for="score in STARS"
        :key="score"
        type="button"
        class="star-btn"
        :class="{ 'is-readonly': readonly }"
        :aria-label="`${score} 星`"
        :aria-checked="modelValue === score"
        role="radio"
        @mouseenter="onEnter(score)"
        @click="select(score)"
      >
        <svg
          class="star-icon"
          :width="size"
          :height="size"
          viewBox="0 0 24 24"
          :fill="isLit(score) ? '#FFB400' : '#dcdfe6'"
        >
          <path :d="STAR_PATH" />
        </svg>
      </button>
    </div>
    <span class="star-label" :style="{ color: labelColor }">{{ labelText }}</span>
  </div>
</template>

<style scoped>
.star-rating {
  display: inline-flex;
  align-items: center;
  gap: 12px;
}
.star-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.star-btn {
  display: inline-flex;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  line-height: 0;
  transition: transform 0.15s ease;
}
.star-btn:hover {
  transform: scale(1.12);
}
.star-btn.is-readonly {
  cursor: default;
}
.star-btn.is-readonly:hover {
  transform: none;
}
.star-icon {
  display: block;
}
.star-label {
  font-size: 14px;
  font-weight: 600;
  transition: color 0.15s ease;
}
</style>
