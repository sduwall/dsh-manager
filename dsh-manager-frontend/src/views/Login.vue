<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import type { AuthMode } from '@/api/auth'
import { ElMessage } from 'element-plus'

const router = useRouter()
const authStore = useAuthStore()

const mode = ref<AuthMode>('API_KEY')
const credential = ref('')

function submit() {
  if (!credential.value.trim()) {
    ElMessage.warning(mode.value === 'API_KEY' ? '请输入 API Key' : '请输入 Token')
    return
  }
  authStore.login(mode.value, credential.value.trim())
  ElMessage.success('登录成功')
  void router.push('/online')
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <template #header>
        <div class="login-title">客户端管控台</div>
      </template>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="鉴权方式">
          <el-radio-group v-model="mode">
            <el-radio-button value="API_KEY">API Key</el-radio-button>
            <el-radio-button value="TOKEN">Token</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="mode === 'API_KEY' ? 'API Key' : 'Bearer Token'">
          <el-input
            v-model="credential"
            :placeholder="mode === 'API_KEY' ? '请输入 X-Api-Key' : '请输入 Authorization: Bearer <token>'"
            show-password
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" class="login-submit" @click="submit">进入管控台</el-button>
      </el-form>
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
</style>
