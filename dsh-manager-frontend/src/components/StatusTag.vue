<script setup lang="ts">
import { computed } from 'vue'
import type { SessionStatus } from '@/types/api'

const props = withDefaults(defineProps<{ status: SessionStatus }>(), {})

const CONFIG: Record<SessionStatus, { label: string; type: 'success' | 'info' | 'danger' | 'warning' }> = {
  ONLINE: { label: '在线', type: 'success' },
  CLOSED: { label: '已关闭', type: 'info' },
  TIMEOUT: { label: '超时', type: 'danger' },
  SUPERSEDED: { label: '已接续', type: 'warning' },
}

const tag = computed(() => CONFIG[props.status] ?? { label: props.status, type: 'info' })
</script>

<template>
  <el-tag :type="tag.type" size="small" effect="light">{{ tag.label }}</el-tag>
</template>
