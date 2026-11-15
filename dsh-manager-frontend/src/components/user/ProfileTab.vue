<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { getMe, updateUser, type UserInfo } from '@/api/user'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canUpdateSelf = computed(() => auth.can('user:update:self'))

const me = ref<UserInfo | null>(null)
const loading = ref(false)
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ displayName: '', email: '', password: '' })

const rules: FormRules = {
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  password: [{ min: 8, max: 64, message: '留空则不修改，填写时长度 8~64', trigger: 'blur' }],
}

async function load() {
  loading.value = true
  try {
    me.value = await getMe()
  } catch {
    me.value = null
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())

function openEdit() {
  form.displayName = me.value?.displayName || ''
  form.email = me.value?.email || ''
  form.password = ''
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false || !me.value) return
  submitting.value = true
  try {
    await updateUser(me.value.sub, {
      displayName: form.displayName,
      email: form.email,
      ...(form.password ? { password: form.password } : {}),
    })
    ElMessage.success('资料已保存')
    dialogVisible.value = false
    await load()
    // 顶栏用户名与权限快照同步，无需等下次刷新令牌
    await auth.syncUserInfo().catch(() => undefined)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="tab-panel">
    <div class="tab-actions">
      <el-button v-if="canUpdateSelf" type="primary" @click="openEdit">编辑资料</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </div>

    <el-descriptions v-loading="loading" :column="2" border class="profile-desc">
      <el-descriptions-item label="登录名">{{ me?.username || '-' }}</el-descriptions-item>
      <el-descriptions-item label="用户标识">{{ me?.sub || '-' }}</el-descriptions-item>
      <el-descriptions-item label="显示名">{{ me?.displayName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="邮箱">{{ me?.email || '-' }}</el-descriptions-item>
      <el-descriptions-item label="状态">
        <el-tag :type="me?.enabled ? 'success' : 'info'" size="small">
          {{ me?.enabled ? '启用' : '停用' }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="创建时间">{{ me?.createTime || '-' }}</el-descriptions-item>
      <el-descriptions-item label="角色" :span="2">
        <el-tag v-for="r in me?.roles || []" :key="r" size="small" class="tag-gap">{{ r }}</el-tag>
        <span v-if="!me?.roles?.length">-</span>
      </el-descriptions-item>
      <el-descriptions-item label="有效权限" :span="2">
        <el-tag v-for="p in me?.permissions || []" :key="p" size="small" type="info" class="tag-gap">
          {{ p }}
        </el-tag>
        <span v-if="!me?.permissions?.length">-</span>
      </el-descriptions-item>
    </el-descriptions>

    <el-dialog v-model="dialogVisible" title="编辑个人资料" width="480px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="显示名">
          <el-input v-model="form.displayName" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item label="新密码" prop="password">
          <el-input v-model="form.password" type="password" show-password
                    placeholder="留空表示不修改密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.tab-panel {
  padding: 0 4px 8px;
}
.tab-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}
.profile-desc {
  width: 100%;
  max-width: 900px;
  border-radius: 8px;
  overflow: hidden;
}
.tag-gap {
  margin: 0 4px 4px 0;
}
</style>
