<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { registerUser, type RegisterPayload } from '@/api/user'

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

// ===== 自助注册（匿名可用，恒授予 USER 角色）=====
const registerVisible = ref(false)
const registering = ref(false)
const regFormRef = ref<FormInstance>()
const regForm = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  displayName: '',
  email: '',
})
const regRules: FormRules = {
  username: [
    { required: true, message: '请输入登录名', trigger: 'blur' },
    { min: 3, max: 64, message: '长度 3~64', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_.-]+$/, message: '仅支持字母、数字、_ . -', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 64, message: '长度 8~64', trigger: 'blur' },
  ],
  confirmPassword: [{ required: true, message: '请再次输入密码', trigger: 'blur' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}

function openRegister() {
  regForm.username = ''
  regForm.password = ''
  regForm.confirmPassword = ''
  regForm.displayName = ''
  regForm.email = ''
  registerVisible.value = true
  regFormRef.value?.clearValidate()
}

async function onRegister() {
  const valid = await regFormRef.value?.validate().catch(() => false)
  if (valid === false) return
  if (regForm.password !== regForm.confirmPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  registering.value = true
  try {
    const payload: RegisterPayload = {
      username: regForm.username.trim(),
      password: regForm.password,
      displayName: regForm.displayName || undefined,
      email: regForm.email || undefined,
    }
    await registerUser(payload)
    registerVisible.value = false
    ElMessage.success('注册成功，请点击「使用统一身份认证登录」')
  } finally {
    registering.value = false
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
      <el-button class="login-submit register-submit" @click="openRegister">注册账号</el-button>
      <p v-if="errorText" class="login-error">{{ errorText }}</p>
      <p class="login-hint">由 OIDC 身份提供方统一认证</p>
    </el-card>

    <el-dialog v-model="registerVisible" title="注册账号" width="440px" destroy-on-close>
      <el-form ref="regFormRef" :model="regForm" :rules="regRules" label-width="90px">
        <el-form-item label="登录名" prop="username">
          <el-input v-model="regForm.username" placeholder="字母、数字、_ . -" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="regForm.password" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="regForm.confirmPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="显示名">
          <el-input v-model="regForm.displayName" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="regForm.email" />
        </el-form-item>
      </el-form>
      <p class="register-hint">新账号默认拥有普通用户权限，仅可查看与修改自己的资料。</p>
      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="registering" @click="onRegister">注册</el-button>
      </template>
    </el-dialog>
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
  border-radius: 10px;
}
.login-card :deep(.el-card__body) {
  padding: 24px 20px 20px;
}
.login-title {
  text-align: center;
  font-size: 18px;
  font-weight: 600;
}
.login-submit {
  width: 100%;
  margin-left: 0;
}
/* Element Plus 给相邻按钮默认加 margin-left:10px，撑满宽度时会溢出右边，必须显式清零 */
.register-submit {
  margin-top: 12px;
  margin-left: 0;
}
.login-error {
  margin: 12px 0 0;
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.5;
  text-align: center;
}
.login-hint {
  margin: 16px 0 0;
  color: #909399;
  font-size: 12px;
  text-align: center;
}
.register-hint {
  margin: 8px 0 0;
  padding-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.7;
}
</style>
