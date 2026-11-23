<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import CapabilityManagePane from '@/components/CapabilityManagePane.vue'
import {
  getPluginSetting,
  savePluginSetting,
  type PluginSetting as Setting,
} from '@/api/plugin'

// ===== 分发设置 =====
const setting = reactive<Setting>({ sourceBaseUrl: '', storagePath: '' })
const settingLoading = ref(false)

async function loadSetting() {
  settingLoading.value = true
  try {
    const s = await getPluginSetting()
    setting.sourceBaseUrl = s.sourceBaseUrl
    setting.storagePath = s.storagePath
  } catch {
    /* 拦截器已提示 */
  } finally {
    settingLoading.value = false
  }
}

async function saveSetting() {
  try {
    const s = await savePluginSetting({
      sourceBaseUrl: setting.sourceBaseUrl || undefined,
      storagePath: setting.storagePath || undefined,
    })
    setting.sourceBaseUrl = s.sourceBaseUrl
    setting.storagePath = s.storagePath
    ElMessage.success('设置已保存')
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => {
  void loadSetting()
})
</script>

<template>
  <el-tabs type="border-card">
    <el-tab-pane label="插件管理">
      <CapabilityManagePane cap-type="PLUGIN" />
    </el-tab-pane>
    <el-tab-pane label="技能管理">
      <CapabilityManagePane cap-type="SKILL" />
    </el-tab-pane>
    <el-tab-pane label="分发设置">
      <el-form :model="setting" label-width="140px" style="max-width: 640px" v-loading="settingLoading">
        <el-form-item label="插件/技能源地址">
          <el-input v-model="setting.sourceBaseUrl" placeholder="如 https://registry.npmjs.org" />
          <div class="hint">npm registry 基址，插件与技能共用；拉取/回源按 {base}/{包}/-/{包}-{版本}.tgz 取包</div>
        </el-form-item>
        <el-form-item label="本地存储路径">
          <el-input v-model="setting.storagePath" placeholder="如 ./data/plugins" />
          <div class="hint">管控端存放插件/技能 .tgz 的根目录（相对或绝对路径，内部按 PLUGIN/SKILL/RECIPE 子目录分层）</div>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="saveSetting">保存设置</el-button>
        </el-form-item>
      </el-form>
    </el-tab-pane>
  </el-tabs>
</template>

<style scoped>
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
  margin-top: 2px;
}
</style>
