<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Monitor,
  PieChart,
  Warning,
  SwitchButton,
  Refresh,
  Cpu,
  DataLine,
  UserFilled,
  ChatDotRound,
  Promotion,
  Timer,
  Aim,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useReleaseUpdate } from '@/composables/useReleaseUpdate'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const activeMenu = () => route.path

// 新版本红点：最新版本与本地已读版本不一致时，在「发版轨迹」菜单项上显示红点
const { hasUpdate, loadLatest } = useReleaseUpdate()

onMounted(() => {
  void loadLatest()
})

function logout() {
  authStore.logout()
  void router.push('/login')
}

function refreshPage() {
  // 头部刷新：触发整页重新查询，留作各页面 onMounted 自行加载的辅助开关
  window.dispatchEvent(new CustomEvent('workbuddy:refresh-page'))
}
</script>

<template>
  <el-container class="app-layout">
    <el-aside width="220px" class="app-aside">
      <div class="app-logo">客户端管控台</div>
      <el-menu :default-active="activeMenu()" router background-color="#001529"
               text-color="rgba(255,255,255,0.68)" active-text-color="#ffffff">
        <el-menu-item index="/online">
          <el-icon><Monitor /></el-icon>
          <span>实时在线监控</span>
        </el-menu-item>
        <el-menu-item index="/stats/version">
          <el-icon><PieChart /></el-icon>
          <span>版本分布统计</span>
        </el-menu-item>
        <el-menu-item index="/exceptions">
          <el-icon><Warning /></el-icon>
          <span>异常追踪</span>
        </el-menu-item>
        <el-menu-item index="/capability">
          <el-icon><DataLine /></el-icon>
          <span>插件与技能分析</span>
        </el-menu-item>
        <el-menu-item index="/models">
          <el-icon><Cpu /></el-icon>
          <span>模型管理</span>
        </el-menu-item>
        <el-menu-item index="/feedback">
          <el-icon><ChatDotRound /></el-icon>
          <span>用户反馈</span>
        </el-menu-item>
        <el-menu-item index="/releases">
          <el-icon><Promotion /></el-icon>
          <span>发版轨迹</span>
          <span v-if="hasUpdate" class="menu-dot" aria-label="有新版本" />
        </el-menu-item>
        <el-menu-item index="/rate-limit-config">
          <el-icon><Timer /></el-icon>
          <span>限流配置</span>
        </el-menu-item>
        <el-menu-item index="/track-config">
          <el-icon><Aim /></el-icon>
          <span>埋点配置</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="app-header">
        <span class="app-header-title">{{ route.meta.title ?? '客户端管控台' }}</span>
        <div class="app-header-actions">
          <el-button size="small" :icon="Refresh" text @click="refreshPage">刷新</el-button>
          <div class="app-admin">
            <el-avatar :size="28" class="app-admin-avatar">
              <el-icon><UserFilled /></el-icon>
            </el-avatar>
            <span class="app-admin-name">管理员</span>
          </div>
          <el-button size="small" :icon="SwitchButton" text @click="logout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="app-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.app-layout { height: 100vh; }
.app-aside { background-color: #001529; }
.app-logo {
  height: 56px; line-height: 56px; text-align: center;
  color: #fff; font-size: 16px; font-weight: 600; letter-spacing: 1px;
}
.app-header {
  display: flex; align-items: center; justify-content: space-between;
  border-bottom: 1px solid #e8e8e8; background: #fff;
  padding: 0 20px;
  height: 56px;
}
.app-header-actions {
  display: flex; align-items: center; gap: 8px;
}
.app-admin {
  display: inline-flex; align-items: center; gap: 6px;
  padding: 2px 6px;
  border-radius: 16px;
  background: #f5f7fa;
  cursor: default;
}
.app-admin-avatar {
  background: linear-gradient(135deg, #2f6cff, #5aa1ff);
  color: #fff;
}
.app-admin-name { color: #1f2a44; font-size: 13px; line-height: 1; }
/* 发版轨迹菜单红点：有新版本时提示 */
.menu-dot {
  position: absolute;
  top: 50%;
  right: 18px;
  width: 8px;
  height: 8px;
  margin-top: -10px;
  border-radius: 50%;
  background: #f56c6c;
  box-shadow: 0 0 0 2px rgba(245, 108, 108, 0.18);
}
.app-header-title { font-size: 15px; font-weight: 600; color: #303133; }
.app-main { background: #f5f7fa; overflow-y: auto; }
</style>
