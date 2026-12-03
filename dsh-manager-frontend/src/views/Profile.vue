<script setup lang="ts">
/**
 * 个人中心：我的资料 / 修改密码 / 我的操作记录。
 *
 * 三块都只作用于「自己」：资料走 /users/me 与 /users/update/{自己}（user:update:self），
 * 操作记录走 /audit/mine（按 operator_sub 过滤），不需要审计查看权限。
 */
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getMe, updateUser, type UserInfo } from '@/api/user'
import { get } from '@/api/request'
import type { AuditLogItem } from '@/api/audit'

const me = ref<UserInfo | null>(null)
const loading = ref(false)
const records = ref<AuditLogItem[]>([])
const recordsLoading = ref(false)

const profile = reactive({ displayName: '', email: '' })
const password = reactive({ next: '', confirm: '' })
const savingProfile = ref(false)
const savingPassword = ref(false)

async function loadMe() {
  loading.value = true
  try {
    me.value = await getMe()
    profile.displayName = me.value.displayName || ''
    profile.email = me.value.email || ''
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function loadRecords() {
  recordsLoading.value = true
  try {
    records.value = await get<AuditLogItem[]>('/v1/audit/mine', { params: { limit: 50 } })
  } catch {
    records.value = []
  } finally {
    recordsLoading.value = false
  }
}

async function saveProfile() {
  if (!me.value) return
  savingProfile.value = true
  try {
    me.value = await updateUser(me.value.sub, {
      displayName: profile.displayName.trim(),
      email: profile.email.trim(),
    })
    ElMessage.success('资料已保存')
  } catch {
    /* 拦截器已提示 */
  } finally {
    savingProfile.value = false
  }
}

async function savePassword() {
  if (!me.value) return
  if (password.next.length < 6) {
    ElMessage.warning('新密码至少 6 位')
    return
  }
  if (password.next !== password.confirm) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  savingPassword.value = true
  try {
    await updateUser(me.value.sub, { password: password.next })
    password.next = ''
    password.confirm = ''
    ElMessage.success('密码已修改，下次登录请使用新密码')
  } catch {
    /* 拦截器已提示 */
  } finally {
    savingPassword.value = false
  }
}

onMounted(() => {
  void loadMe()
  void loadRecords()
})
</script>

<template>
  <div class="page" v-loading="loading">
    <el-row :gutter="12">
      <el-col :span="12">
        <el-card shadow="never">
          <div class="card-title">我的资料</div>
          <el-form label-width="90px">
            <el-form-item label="登录名">
              <el-input :model-value="me?.username" disabled />
            </el-form-item>
            <el-form-item label="显示名">
              <el-input v-model="profile.displayName" maxlength="64" />
            </el-form-item>
            <el-form-item label="邮箱">
              <el-input v-model="profile.email" maxlength="128" placeholder="选填" />
            </el-form-item>
            <el-form-item label="角色">
              <div class="roles">
                <el-tag v-for="r in me?.roles ?? []" :key="r" size="small" effect="plain">{{ r }}</el-tag>
                <span v-if="!me?.roles?.length" class="hint">无</span>
              </div>
            </el-form-item>
          </el-form>
          <el-button type="primary" :loading="savingProfile" @click="saveProfile">保存资料</el-button>
        </el-card>
      </el-col>

      <el-col :span="12">
        <el-card shadow="never">
          <div class="card-title">修改密码</div>
          <el-form label-width="90px">
            <el-form-item label="新密码">
              <el-input v-model="password.next" type="password" show-password maxlength="64" />
            </el-form-item>
            <el-form-item label="确认密码">
              <el-input v-model="password.confirm" type="password" show-password maxlength="64" />
            </el-form-item>
          </el-form>
          <div class="hint block">改完密码后其它设备上已登录的会话不会被强制下线，如需强制下线请联系管理员。</div>
          <el-button type="primary" :loading="savingPassword" @click="savePassword">修改密码</el-button>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never" class="records">
      <div class="card-title">
        我的操作记录
        <el-button link type="primary" size="small" style="margin-left: 8px" @click="loadRecords">刷新</el-button>
      </div>
      <el-table :data="records" v-loading="recordsLoading" border stripe size="small">
        <el-table-column prop="createTime" label="时间" width="170" />
        <el-table-column label="模块" width="110">
          <template #default="{ row }">{{ row.moduleLabel || row.module }}</template>
        </el-table-column>
        <el-table-column label="动作" width="90">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.actionLabel || row.action }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="请求" min-width="240">
          <template #default="{ row }">
            <span class="mono">{{ row.requestMethod }} {{ row.requestUri }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.result === 'FAIL' ? 'danger' : 'success'">
              {{ row.result === 'FAIL' ? '失败' : '成功' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="80">
          <template #default="{ row }">{{ row.durationMs }}ms</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.page {
  padding: 4px;
}
.card-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
  display: flex;
  align-items: center;
}
.roles {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}
.hint {
  color: #909399;
  font-size: 12px;
}
.block {
  margin-bottom: 10px;
  line-height: 1.6;
}
.records {
  margin-top: 12px;
}
.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}
</style>
