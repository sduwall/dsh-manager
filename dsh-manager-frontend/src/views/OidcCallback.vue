<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const loading = ref(true)
const errorText = ref('')

onMounted(async () => {
  try {
    await authStore.handleCallback(window.location.search)
    await router.replace('/online')
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : '登录回调处理失败'
    loading.value = false
  }
})

function backToLogin() {
  void router.replace('/login')
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <template #header>
        <div class="login-title">统一身份认证</div>
      </template>
      <div v-if="loading" class="callback-status">正在完成登录，请稍候…</div>
      <template v-else>
        <p class="login-error">{{ errorText }}</p>
        <el-button type="primary" class="login-submit" @click="backToLogin">返回登录</el-button>
      </template>
    </el-card>
  </div>
</template>

<style scoped>
.login-page {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f0f2f5;
}
.login-card {
  width: 380px;
}
.login-title {
  text-align: center;
  font-size: 18px;
  font-weight: 600;
}
.login-submit {
  width: 100%;
}
.callback-status {
  padding: 8px 0;
  color: #606266;
  font-size: 14px;
  text-align: center;
}
.login-error {
  margin: 0 0 14px;
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
  text-align: center;
}
</style>
