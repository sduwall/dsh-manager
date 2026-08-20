<script setup lang="ts">
import { ElMessage } from 'element-plus'

const props = withDefaults(defineProps<{ ip?: string | null }>(), {})

function copy() {
  if (!props.ip) return
  void navigator.clipboard.writeText(props.ip).then(() => {
    ElMessage.success(`已复制 IP: ${props.ip}`)
  })
}
</script>

<template>
  <el-tooltip :content="ip ?? '-'" placement="top">
    <span v-if="ip" class="ip-tag" @click="copy">{{ ip }}</span>
    <span v-else>-</span>
  </el-tooltip>
</template>

<style scoped>
.ip-tag {
  cursor: pointer;
  border-bottom: 1px dashed #c0c4cc;
  padding: 0 2px;
  font-family: Consolas, monospace;
}
</style>
