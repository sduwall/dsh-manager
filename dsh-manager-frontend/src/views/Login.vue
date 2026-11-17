<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { registerUser, type RegisterPayload } from '@/api/user'

const authStore = useAuthStore()

const loading = ref(false)
const switching = ref(false)
const errorText = ref('')

/**
 * 当前浏览器将被登录成谁。
 *
 * <p>点「使用统一身份认证登录」时，IdP 会静默复用浏览器里的会话 Cookie，
 * 用户事先并不知道会进入哪个账号，这里把账号显式查出来并显示在按钮上。
 */
const account = ref(authStore.sessionAccount)
const probing = ref(false)

/** 按钮上只放登录名，避免「登录（admin（管理员））」这种嵌套括号 */
const accountLabel = computed(() => account.value?.username || '')

/** 提示条里展示完整账号：登录名 + 显示名 */
const accountFullLabel = computed(() => {
  const current = account.value
  if (!current) return ''
  return current.displayName && current.displayName !== current.username
    ? `${current.username}（${current.displayName}）`
    : current.username
})

const accountHint = computed(() => {
  const current = account.value
  if (!current) return ''
  if (current.source === 'idp') {
    return '这台浏览器已登录该账号，点击上方按钮将直接以此账号进入；需要换账号请点「切换账号」。'
  }
  return '浏览器跨站限制导致暂时读不到身份提供方的会话状态，这里显示的是本机最近一次登录的账号；需要换账号请点「切换账号」。'
})

async function probeAccount() {
  probing.value = true
  try {
    account.value = await authStore.loadSessionAccount()
  } finally {
    probing.value = false
  }
}

onMounted(() => {
  void probeAccount()
})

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

/**
 * 切换账号：强制 IdP 重新认证。
 *
 * <p>浏览器里通常还留有 IdP 的会话 Cookie，普通登录会直接以旧账号返回，
 * 用户没有输入新账号的机会。prompt=login 让 IdP 忽略该会话并重新出登录表单。
 */
async function switchAccount() {
  errorText.value = ''
  switching.value = true
  try {
    await authStore.switchAccount()
    // 正常流程会整页跳转到 IdP 授权页，不会执行到这里
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : '切换账号失败'
    switching.value = false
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
        使用统一身份认证登录{{ accountLabel ? `（${accountLabel}）` : '' }}
      </el-button>
      <div v-if="accountLabel" class="account-hint">
        <span class="account-tag" :class="account?.source">{{
          account?.source === 'idp' ? '当前账号' : '上次登录'
        }}</span>
        <span class="account-name">{{ accountFullLabel }}</span>
        <el-button link type="primary" class="account-refresh" :loading="probing" @click="probeAccount">
          刷新
        </el-button>
      </div>
      <p v-if="accountHint" class="account-desc">{{ accountHint }}</p>
      <el-button class="login-submit register-submit" :loading="switching" @click="switchAccount">
        切换账号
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
.account-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding: 8px 10px;
  background: #f4f6f8;
  border-radius: 6px;
  font-size: 13px;
  color: #4e5969;
}
.account-tag {
  flex: none;
  padding: 1px 7px;
  border-radius: 4px;
  background: #165dff;
  color: #fff;
  font-size: 12px;
  line-height: 18px;
}
.account-tag.local {
  background: #909399;
}
.account-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #1f2329;
  font-weight: 600;
}
.account-refresh {
  flex: none;
  padding: 0;
  font-size: 12px;
}
.account-desc {
  margin: 8px 0 0;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
  text-align: left;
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
