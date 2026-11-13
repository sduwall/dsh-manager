<script setup lang="ts">
import { ref } from 'vue'
import { useAuthStore } from '@/stores/auth'

const authStore = useAuthStore()

const loading = ref(false)
const errorText = ref('')

async function startLogin() {
  errorText.value = ''
  loading.value = true
  try {
    await authStore.startLogin()
    // 正常流程会整页跳转到 IdP 授权页，不会执行到这里
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : '跳转统一身份认证失败'
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <template #header>
        <div class="login-title">客户端管控台</div>
      </template>
      <el-button type="primary" class="login-submit" :loading="loading" @click="startLogin">
        使用统一身份认证登录
      </el-button>
      <p v-if="errorText" class="login-error">{{ errorText }}</p>
      <p class="login-hint">由 OIDC 身份提供方统一认证</p>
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
.login-error {
  margin: 12px 0 0;
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
  text-align: center;
}
.login-hint {
  margin: 14px 0 0;
  color: #909399;
  font-size: 12px;
  text-align: center;
}
</style>
