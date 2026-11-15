<script setup lang="ts">
/**
 * 字典配置项控件：按前端内置 schema 的 valueType 渲染对应 Element Plus 控件。
 * 表里只有 dict_value 这一个值（varchar(100) 纯字符串），控件类型 / 范围 / 选项不落库。
 * 对外统一用字符串 v-model，数值/布尔在此处转换，避免父组件模板里写箭头函数产生隐式 any。
 */
import { computed } from 'vue'
import type { DictSchema } from '@/api/generalSetting'

const props = defineProps<{
  schema: DictSchema
  modelValue: string
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
}>()

const textValue = computed({
  get: () => props.modelValue ?? '',
  set: (v: unknown) => emit('update:modelValue', v == null ? '' : String(v)),
})

const numberValue = computed({
  get: () => Number(props.modelValue) || 0,
  set: (v: unknown) => emit('update:modelValue', v == null ? '' : String(v)),
})

const boolValue = computed({
  get: () => props.modelValue === 'true',
  set: (v: unknown) => emit('update:modelValue', String(v) === 'true' ? 'true' : 'false'),
})

const sliderValue = computed({
  get: () => Number(props.modelValue) || 0,
  set: (v: unknown) => emit('update:modelValue', String(Array.isArray(v) ? v[0] : v)),
})
</script>

<template>
  <el-switch v-if="schema.valueType === 'switch'" v-model="boolValue" />

  <el-input-number v-else-if="schema.valueType === 'number'" v-model="numberValue"
                   :min="schema.min ?? 0" :max="schema.max ?? 999999" />

  <div v-else-if="schema.valueType === 'hue'" class="dc-hue-row">
    <el-slider v-model="sliderValue" :min="schema.min ?? 0" :max="schema.max ?? 360"
               :show-tooltip="false" class="dc-hue-slider" />
    <span class="dc-swatch" :style="{ background: `hsl(${Number(modelValue)}, 52%, 91%)` }" />
    <span class="dc-hue-value">{{ Number(modelValue) }}°</span>
  </div>

  <el-select v-else-if="schema.valueType === 'select'" v-model="textValue" style="width: 320px">
    <el-option v-for="opt in schema.options ?? []" :key="opt.value" :label="opt.label" :value="opt.value" />
  </el-select>

  <!-- 多行清单类配置（如鉴权放行路径）：允许逗号 / 分号 / 换行分隔，后端按同一规则解析 -->
  <el-input v-else-if="schema.valueType === 'textarea'" v-model="textValue" type="textarea"
            :rows="3" class="dc-textarea" maxlength="100" show-word-limit resize="vertical" />

  <el-input v-else v-model="textValue" style="width: 320px" maxlength="100" show-word-limit />
</template>

<style scoped>
.dc-hue-row { display: flex; align-items: center; gap: 12px; width: 360px; }
.dc-hue-slider { flex: 1; }
.dc-swatch {
  width: 28px; height: 28px; flex: none; border-radius: 6px;
  border: 1px solid #dcdfe6;
}
.dc-hue-value { width: 36px; flex: none; font-size: 13px; color: #606266; }
.dc-textarea { width: 100%; max-width: 560px; }
.dc-textarea :deep(.el-textarea__inner) { line-height: 1.7; }
</style>
