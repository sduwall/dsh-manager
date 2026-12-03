<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Lock } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const from = computed(() => {
  const raw = route.query.from
  return typeof raw === 'string' && raw ? raw : ''
})
const userName = computed(() => auth.user?.name || auth.user?.preferredUsername || '当前账号')

function refresh() {
  // 走一次完整加载：既重新拉菜单，也避免复用被拒绝的页面状态
  window.location.reload()
}

function backToLogin() {
  auth.logout()
  void router.push('/login')
}
</script>

<template>
  <div class="forbidden-page">
    <div class="forbidden-card">
      <div class="forbidden-icon">
        <el-icon :size="30"><Lock /></el-icon>
      </div>
      <h2 class="forbidden-title">没有访问权限</h2>
      <p class="forbidden-desc">
        账号「{{ userName }}」没有该页面的菜单权限，无法打开
        <span v-if="from" class="forbidden-path">{{ from }}</span>
        <span v-else>此页面</span>。
      </p>
      <p class="forbidden-tip">如需访问，请联系管理员为你的角色开通对应菜单；刚被授权的话，刷新页面即可生效。</p>
      <div class="forbidden-actions">
        <el-button type="primary" @click="refresh">刷新重试</el-button>
        <el-button @click="backToLogin">退出登录</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.forbidden-page {
  min-height: calc(100vh - 56px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 16px;
}
.forbidden-card {
  width: min(520px, 100%);
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 10px;
  padding: 36px 40px 32px;
  text-align: center;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.04);
}
.forbidden-icon {
  width: 64px;
  height: 64px;
  margin: 0 auto 18px;
  border-radius: 50%;
  background: #fdf6ec;
  color: #e6a23c;
  display: flex;
  align-items: center;
  justify-content: center;
}
.forbidden-title {
  margin: 0 0 12px;
  font-size: 20px;
  font-weight: 600;
  color: #303133;
}
.forbidden-desc {
  margin: 0 0 10px;
  font-size: 14px;
  line-height: 1.8;
  color: #606266;
}
.forbidden-path {
  display: inline-block;
  padding: 0 6px;
  border-radius: 4px;
  background: #f4f4f5;
  color: #909399;
  font-family: Consolas, monospace;
  font-size: 13px;
}
.forbidden-tip {
  margin: 0 0 22px;
  font-size: 13px;
  color: #909399;
  line-height: 1.7;
}
.forbidden-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
}
</style>
