<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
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
  Box,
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

// ===== 背景色选择条：右下角悬浮，拖动色相实时改变内容区背景 =====
const BG_HUE_KEY = 'dsh-bg-hue'
/** 默认色相：浅蓝灰，与原 #f5f7fa 背景接近 */
const DEFAULT_HUE = 210
const hue = ref<number>(DEFAULT_HUE)
const hueBarRef = ref<HTMLDivElement>()

/** 内容区背景：基于色相生成清晰可辨的浅色（默认 210 蓝相 → 浅蓝） */
const mainBg = computed(() => `hsl(${hue.value}, 52%, 91%)`)
/** 手柄在色相条上的位置（0~100%） */
const thumbLeft = computed(() => `${(hue.value / 360) * 100}%`)

function persistHue() {
  localStorage.setItem(BG_HUE_KEY, String(hue.value))
}

function hueFromEvent(e: PointerEvent) {
  const el = hueBarRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const ratio = Math.min(Math.max((e.clientX - rect.left) / rect.width, 0), 1)
  hue.value = Math.round(ratio * 360)
}

function onHueDown(e: PointerEvent) {
  ;(e.target as HTMLElement).setPointerCapture?.(e.pointerId)
  hueFromEvent(e)
  window.addEventListener('pointermove', hueFromEvent)
  window.addEventListener('pointerup', onHueUp)
}

function onHueUp() {
  window.removeEventListener('pointermove', hueFromEvent)
  window.removeEventListener('pointerup', onHueUp)
  persistHue()
}

function resetHue() {
  hue.value = DEFAULT_HUE
  persistHue()
}

onMounted(() => {
  const saved = localStorage.getItem(BG_HUE_KEY)
  if (saved != null) {
    const n = Number(saved)
    if (Number.isFinite(n) && n >= 0 && n <= 360) hue.value = n
  }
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
        <el-menu-item index="/plugins">
          <el-icon><Box /></el-icon>
          <span>插件市场管理</span>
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
          <div class="app-admin">
            <el-avatar :size="28" class="app-admin-avatar">
              <el-icon><UserFilled /></el-icon>
            </el-avatar>
            <span class="app-admin-name">管理员</span>
          </div>
          <button class="app-pill" @click="refreshPage">
            <el-icon class="app-pill-icon"><Refresh /></el-icon>
            <span>刷新</span>
          </button>
          <button class="app-pill" @click="logout">
            <el-icon class="app-pill-icon"><SwitchButton /></el-icon>
            <span>退出登录</span>
          </button>
        </div>
      </el-header>
      <el-main class="app-main" :style="{ background: mainBg }">
        <router-view />
      </el-main>
    </el-container>

    <!-- 背景色选择条：右下角悬浮，拖动色相实时改变内容区背景 -->
    <div class="bg-picker" title="拖动色条调整背景色">
      <div ref="hueBarRef" class="bg-picker-hue" @pointerdown="onHueDown">
        <span class="bg-picker-thumb" :style="{ left: thumbLeft }" />
      </div>
      <button class="bg-picker-reset" title="恢复默认背景色" @click="resetHue">↺</button>
    </div>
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
/* 顶部胶囊：管理员/刷新/退出登录统一样式（背景 + 圆角 + 32px 高度） */
.app-admin,
.app-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 12px;
  border-radius: 16px;
  background: #f5f7fa;
  color: #1f2a44;
  font-size: 13px;
  line-height: 1;
  border: none;
  cursor: pointer;
  transition: background 0.18s;
}
.app-pill { padding: 0 14px; }
.app-pill:hover { background: #eaf1ff; }
.app-pill-icon { font-size: 14px; color: #4b5563; }
/* 管理员是展示型胶囊，禁用鼠标指针 + hover 反馈 */
.app-admin { cursor: default; padding: 0 10px 0 6px; }
.app-admin:hover { background: #f5f7fa; }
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

/* 背景色选择条（右下角悬浮） */
.bg-picker {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 2000;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid #e8e8e8;
  border-radius: 20px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.12);
}
.bg-picker-hue {
  position: relative;
  width: 180px;
  height: 14px;
  border-radius: 7px;
  cursor: pointer;
  touch-action: none;
  background: linear-gradient(
    to right,
    #ff0000,
    #ffff00,
    #00ff00,
    #00ffff,
    #0000ff,
    #ff00ff,
    #ff0000
  );
}
.bg-picker-thumb {
  position: absolute;
  top: 50%;
  width: 18px;
  height: 18px;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  background: #fff;
  border: 2px solid #ffffff;
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.15), 0 1px 3px rgba(0, 0, 0, 0.3);
}
.bg-picker-reset {
  border: none;
  background: transparent;
  cursor: pointer;
  font-size: 16px;
  line-height: 1;
  color: #606266;
  padding: 2px 4px;
}
.bg-picker-reset:hover {
  color: #303133;
}
</style>
