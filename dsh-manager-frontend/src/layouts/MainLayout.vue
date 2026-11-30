<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch, markRaw, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Monitor,
  PieChart,
  Warning,
  SwitchButton,
  Cpu,
  DataLine,
  UserFilled,
  ChatDotRound,
  ChatLineRound,
  Promotion,
  Switch,
  Timer,
  Aim,
  Box,
  Setting,
  Connection,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useGeneralSettingStore } from '@/stores/generalSetting'
import { useReleaseUpdate } from '@/composables/useReleaseUpdate'
import { navigationPending, preloadViews } from '@/router'

interface MenuEntry {
  path: string
  label: string
  icon: Component
  /** 详情页等无独立菜单项的路径前缀，用于把高亮归属到父菜单 */
  alias?: string[]
  /** 是否承载「发版轨迹」新版本红点 */
  dot?: boolean
  /** 可见性权限点：无此权限则菜单项不展示（路由守卫同步拦截直接输 URL） */
  permission?: string
}
interface MenuGroup {
  key: string
  title: string
  icon: Component
  entries: MenuEntry[]
}

/** 侧栏大类：数据驱动，新增页面只需往对应组里加一项，无需改模板。 */
const allGroups: MenuGroup[] = [
  {
    key: 'monitor', title: '运行监控', icon: markRaw(Monitor),
    entries: [
      { path: '/online', label: '实时在线监控', icon: markRaw(Monitor), alias: ['/session/'] },
      { path: '/centrifugo', label: '实时通道运维', icon: markRaw(Connection), permission: 'centrifugo:monitor' },
      { path: '/stats/version', label: '版本分布统计', icon: markRaw(PieChart) },
      { path: '/exceptions', label: '异常追踪', icon: markRaw(Warning) },
    ],
  },
  {
    key: 'capability', title: '能力分析', icon: markRaw(DataLine),
    entries: [
      { path: '/capability', label: '插件与技能分析', icon: markRaw(DataLine), alias: ['/capability/detail'] },
    ],
  },
  {
    key: 'resource', title: '资源分发', icon: markRaw(Box),
    entries: [
      { path: '/models', label: '模型管理', icon: markRaw(Cpu), permission: 'model:manage' },
      { path: '/plugins', label: '插件市场管理', icon: markRaw(Box), permission: 'plugin:manage' },
      { path: '/recipes', label: '配方管理', icon: markRaw(Box), permission: 'recipe:manage' },
      // 工作台按单个工作台授权：使用授权用户也要能进入页面查看，故这里不设菜单级权限。
      { path: '/workspaces', label: '工作台管理', icon: markRaw(Box) },
      { path: '/releases', label: '发版轨迹', icon: markRaw(Promotion), dot: true },
    ],
  },
  {
    key: 'operation', title: '用户运营', icon: markRaw(ChatDotRound),
    entries: [
      { path: '/feedback', label: '用户反馈', icon: markRaw(ChatDotRound), alias: ['/feedback/'] },
      { path: '/feedback/conversations', label: '反馈会话', icon: markRaw(ChatLineRound), permission: 'feedback:manage' },
    ],
  },
  {
    key: 'system', title: '系统配置', icon: markRaw(Setting),
    entries: [
      { path: '/general-config', label: '通用配置', icon: markRaw(Setting), permission: 'general-config:manage' },
      { path: '/rate-limit-config', label: '限流配置', icon: markRaw(Timer), permission: 'rate-limit:manage' },
      { path: '/track-config', label: '埋点配置', icon: markRaw(Aim), permission: 'track-config:manage' },
      // 所有登录用户都能进入（普通用户可查看/修改自己的资料），页面内部按权限点分 tab
      { path: '/users', label: '用户与权限', icon: markRaw(UserFilled) },
    ],
  },
]

const authStore = useAuthStore()

/**
 * 按权限点过滤可见菜单：无权限的菜单项不展示；整组都不可见时连分组一起隐藏。
 * 这里只控制展示，真正的拦截在路由守卫（防止直接输 URL 绕过）。
 */
const groups = computed<MenuGroup[]>(() => allGroups
  .map((g) => ({ ...g, entries: g.entries.filter((e) => !e.permission || authStore.can(e.permission)) }))
  .filter((g) => g.entries.length > 0))

const allEntries = computed(() => groups.value.flatMap((g) => g.entries))

/** 把详情页路径映射回它所属的菜单项，避免详情页时整栏无高亮。 */
function menuPathFor(path: string): string {
  if (allEntries.value.some((e) => e.path === path)) return path
  const aliased = allEntries.value.find((e) => e.alias?.some((prefix) => path.startsWith(prefix)))
  return aliased?.path ?? path
}

function groupKeyFor(path: string): string {
  const target = menuPathFor(path)
  const visible = groups.value
  return visible.find((g) => g.entries.some((e) => e.path === target))?.key ?? visible[0]?.key ?? 'monitor'
}

const route = useRoute()
const router = useRouter()
const general = useGeneralSettingStore()

/**
 * 菜单高亮自己维护，不再依赖 el-menu 的 router 模式。
 * 原因：Element Plus 垂直菜单点击时**不会立即更新 activeIndex**，只 emit select，
 * 要等 defaultActive 随路由变化后才高亮；路由 / 懒加载稍慢时表现为「点了没反应，要点两次」。
 * 这里在 select 时先写入 activeMenu，点击瞬间即高亮，再由 watch(route.path) 与真实路由对齐。
 */
const activeMenu = ref(menuPathFor(route.path))
const initialOpeneds = [groupKeyFor(route.path)]
const menuRef = ref<{ open: (index: string) => void } | null>(null)

function onMenuSelect(index: string) {
  if (!index.startsWith('/')) return
  activeMenu.value = index
  if (index === route.path) return
  void router.push(index).catch(() => {
    // 重复导航 / 被守卫拦截：高亮由 watch(route.path) 自动纠正
  })
}

/** 切换页面时自动展开目标大类（unique-opened 下侧栏始终只展开一组，避免菜单过长）。 */
function syncOpenedGroup(path: string) {
  // el-menu.open() 依赖 subMenus 注册，首帧可能尚未完成，失败时静默跳过即可
  try {
    menuRef.value?.open(groupKeyFor(path))
  } catch {
    // 忽略：下一帧路由变化会再次同步
  }
}

watch(() => route.path, (path) => {
  activeMenu.value = menuPathFor(path)
  syncOpenedGroup(path)
})

// 新版本红点：最新版本与本地已读版本不一致时，在「发版轨迹」上显示红点
const { hasUpdate, loadLatest } = useReleaseUpdate()

const platformName = computed(() => general.platformName)
const hue = computed(() => general.effectiveHue)
const mainBg = computed(() => `hsl(${hue.value}, 52%, 91%)`)
const thumbLeft = computed(() => `${(hue.value / 360) * 100}%`)
const hueBarRef = ref<HTMLDivElement>()
const showDot = computed(() => general.showReleaseDot && hasUpdate.value)

// 色相调节条默认折叠，鼠标移入才展开；拖动期间强制保持展开。
// 若不锁定，鼠标拖出浮层时 :hover 丢失会让色条收起、宽度变 0，色相计算随之失真。
const pickerRef = ref<HTMLDivElement>()
const pickerHovered = ref(false)
const pickerDragging = ref(false)
const pickerExpanded = computed(() => pickerHovered.value || pickerDragging.value)

/** 折叠态浮层不接收指针事件，仅靠 mouseleave 收起不够稳；用几何判断兜底。 */
function onPickerMove(e: PointerEvent) {
  if (!pickerExpanded.value || pickerDragging.value) return
  const el = pickerRef.value
  if (!el) return
  const r = el.getBoundingClientRect()
  if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) {
    pickerHovered.value = false
  }
}

function hueFromEvent(e: PointerEvent) {
  const el = hueBarRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  if (!rect.width) return
  const ratio = Math.min(Math.max((e.clientX - rect.left) / rect.width, 0), 1)
  general.setLocalHue(ratio * 360, false)
}

function onHueDown(e: PointerEvent) {
  ;(e.target as HTMLElement).setPointerCapture?.(e.pointerId)
  hueFromEvent(e)
  pickerDragging.value = true
  window.addEventListener('pointermove', hueFromEvent)
  window.addEventListener('pointerup', onHueUp)
  window.addEventListener('pointercancel', onHueUp)
}

function onHueUp() {
  window.removeEventListener('pointermove', hueFromEvent)
  window.removeEventListener('pointerup', onHueUp)
  window.removeEventListener('pointercancel', onHueUp)
  pickerDragging.value = false
  // 拖动结束后一次性落盘本机偏好
  general.setLocalHue(general.effectiveHue)
}

function resetHue() {
  general.clearLocalHue()
}

/** 平台名称变化后同步浏览器标签页标题（router.afterEach 只在导航时更新）。 */
watch([() => route.meta.title, platformName], ([title, name]) => {
  document.title = `${String(title ?? name)} - ${name}`
}, { immediate: true })

onMounted(() => {
  window.addEventListener('pointermove', onPickerMove)
  void general.load()
  void loadLatest()
  syncOpenedGroup(route.path)

  // 空闲时预取全部页面 chunk，首次点击菜单不再等待网络加载（解决「切换迟钝」）
  const w = window as Window & { requestIdleCallback?: (cb: () => void) => number }
  if (typeof w.requestIdleCallback === 'function') {
    w.requestIdleCallback(() => preloadViews())
  } else {
    window.setTimeout(() => preloadViews(), 300)
  }
})

onUnmounted(() => {
  window.removeEventListener('pointermove', onPickerMove)
})

async function logout() {
  let url: string | null = null
  try {
    url = await authStore.buildLogoutUrl()
  } catch {
    // discovery 不可用等异常：降级为本地登录页
  }
  authStore.logout()
  if (url) {
    window.location.assign(url)
  } else {
    void router.push('/login')
  }
}

/**
 * 切换账号：保留 IdP 会话 Cookie 不管，直接要求 IdP 重新出登录表单。
 *
 * <p>用 prompt=login 而不是「先登出再登录」：登出依赖 end_session 回跳白名单，
 * 白名单未覆盖当前域名时会卡在 IdP 的「已退出」页面；而 prompt=login 直接
 * 跳授权页并强制重新输入凭证，任何域名下都能换账号。
 */
async function switchAccount() {
  try {
    await authStore.switchAccount()
  } catch {
    // 跳转失败时退化为本地登出，至少让用户能重新发起登录
    authStore.logout()
    void router.push('/login')
  }
}

</script>

<template>
  <el-container class="app-layout">
    <el-aside width="228px" class="app-aside">
      <div class="app-logo" :title="platformName">{{ platformName }}</div>
      <div class="app-menu-wrap">
        <el-menu ref="menuRef" :default-active="activeMenu" :default-openeds="initialOpeneds"
                 unique-opened @select="onMenuSelect"
                 background-color="#001529"
                 text-color="rgba(255,255,255,0.68)" active-text-color="#ffffff">
          <el-sub-menu v-for="g in groups" :key="g.key" :index="g.key">
            <template #title>
              <el-icon><component :is="g.icon" /></el-icon>
              <span>{{ g.title }}</span>
              <span v-if="g.entries.some((e) => e.dot) && showDot" class="menu-dot" aria-label="有新版本" />
            </template>
            <el-menu-item v-for="e in g.entries" :key="e.path" :index="e.path">
              <el-icon><component :is="e.icon" /></el-icon>
              <span>{{ e.label }}</span>
              <span v-if="e.dot && showDot" class="menu-dot" aria-label="有新版本" />
            </el-menu-item>
          </el-sub-menu>
        </el-menu>
      </div>
    </el-aside>

    <el-container>
      <el-header class="app-header">
        <span class="app-header-title">{{ route.meta.title ?? platformName }}</span>
        <div class="app-header-actions">
          <div class="app-admin">
            <el-avatar :size="28" class="app-admin-avatar">
              <el-icon><UserFilled /></el-icon>
            </el-avatar>
            <span class="app-admin-name">{{ authStore.user?.name || authStore.user?.preferredUsername || '未登录' }}</span>
          </div>
          <button class="app-pill" @click="switchAccount">
            <el-icon class="app-pill-icon"><Switch /></el-icon>
            <span>切换账号</span>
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

    <!-- 导航反馈：点击菜单立即出现，路由解析完成后消失 -->
    <div v-if="navigationPending" class="nav-progress" />

    <!-- 背景色选择条：右下角悬浮，默认折叠成小圆钮，鼠标移入展开；拖动色相实时改变内容区背景（本机覆盖，优先级高于服务端配置） -->
    <div ref="pickerRef" class="bg-picker" :class="{ 'is-expanded': pickerExpanded }"
         @mouseenter="pickerHovered = true" @mouseleave="pickerHovered = false">
      <div class="bg-picker-body">
        <div ref="hueBarRef" class="bg-picker-hue" title="拖动色条调整背景色" @pointerdown="onHueDown">
          <span class="bg-picker-thumb" :style="{ left: thumbLeft }" />
        </div>
        <button class="bg-picker-reset" title="恢复默认背景色" @click="resetHue">↺</button>
      </div>
      <span class="bg-picker-handle" title="鼠标移入展开背景色调节" aria-hidden="true"
            @mouseenter="pickerHovered = true" />
    </div>
  </el-container>
</template>

<style scoped>
.app-layout { height: 100vh; }
.app-aside {
  background-color: #001529;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.app-logo {
  height: 56px; line-height: 56px; text-align: center; flex: none;
  color: #fff; font-size: 16px; font-weight: 600; letter-spacing: 1px;
  padding: 0 12px;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
/* 唯一滚动容器：分组全部展开时侧栏可滚动，不会被 100vh 裁掉 */
.app-menu-wrap {
  flex: 1; min-height: 0; overflow-y: auto; overflow-x: hidden;
}
.app-menu-wrap::-webkit-scrollbar { width: 6px; }
.app-menu-wrap::-webkit-scrollbar-thumb { background: rgba(255,255,255,0.18); border-radius: 3px; }
.app-menu-wrap :deep(.el-menu) { border-right: none; }
.app-menu-wrap :deep(.el-sub-menu__title) { font-weight: 600; }
.app-header {
  display: flex; align-items: center; justify-content: space-between;
  border-bottom: 1px solid #e8e8e8; background: #fff;
  padding: 0 20px;
  height: 56px;
}
.app-header-actions {
  display: flex; align-items: center; gap: 8px;
}
/* 顶部胶囊：管理员/切换账号/退出登录统一样式（背景 + 圆角 + 32px 高度） */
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
  margin-top: -4px;
  border-radius: 50%;
  background: #f56c6c;
  box-shadow: 0 0 0 2px rgba(245, 108, 108, 0.18);
}
.app-header-title { font-size: 15px; font-weight: 600; color: #303133; }
.app-main { background: #f5f7fa; overflow-y: auto; }

/* 导航进度条：点击菜单即刻反馈 */
.nav-progress {
  position: fixed; top: 56px; left: 228px; right: 0; height: 2px;
  z-index: 3000; overflow: hidden; background: rgba(64, 158, 255, 0.14);
}
.nav-progress::after {
  content: ''; position: absolute; inset: 0; width: 40%;
  background: linear-gradient(90deg, transparent, #409eff, transparent);
  animation: nav-slide 0.9s linear infinite;
}
@keyframes nav-slide {
  from { transform: translateX(-100%); }
  to { transform: translateX(350%); }
}

/* 背景色选择条：右下角悬浮，默认只留一枚调色圆钮，不遮挡也不拦截页面操作 */
.bg-picker {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 2000;
  display: flex;
  align-items: center;
  padding: 8px 10px;
  background: transparent;
  border: 1px solid transparent;
  border-radius: 20px;
  box-shadow: none;
  /* 折叠态只有圆钮接收指针事件，右下角的按钮/分页器照常可点 */
  pointer-events: none;
  transition: background-color 0.22s ease, border-color 0.22s ease, box-shadow 0.22s ease;
}
.bg-picker.is-expanded {
  background: rgba(255, 255, 255, 0.92);
  border-color: #e8e8e8;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.12);
  pointer-events: auto;
}
/* 圆钮固定在最右：展开时色条向左长出，鼠标不会脱离浮层导致反复收起 */
.bg-picker-handle {
  flex: none;
  order: 2;
  box-sizing: border-box;
  width: 20px;
  height: 20px;
  border: 2px solid #ffffff;
  border-radius: 50%;
  background: conic-gradient(#ff0000, #ffff00, #00ff00, #00ffff, #0000ff, #ff00ff, #ff0000);
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.15), 0 1px 3px rgba(0, 0, 0, 0.25);
  pointer-events: auto;
  opacity: 0.65;
  transition: opacity 0.18s ease;
}
.bg-picker-handle:hover,
.bg-picker.is-expanded .bg-picker-handle { opacity: 1; }
.bg-picker-body {
  display: flex;
  align-items: center;
  order: 1;
  gap: 0;
  margin-right: 0;
  transition: gap 0.22s ease, margin-right 0.22s ease;
}
.bg-picker.is-expanded .bg-picker-body {
  gap: 10px;
  margin-right: 10px;
}
.bg-picker-hue {
  position: relative;
  width: 0;
  height: 14px;
  border-radius: 7px;
  cursor: pointer;
  touch-action: none;
  pointer-events: none;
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
  transition: width 0.22s ease;
}
.bg-picker.is-expanded .bg-picker-hue {
  width: 180px;
  pointer-events: auto;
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
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.18s ease;
}
.bg-picker.is-expanded .bg-picker-thumb { opacity: 1; }
.bg-picker-reset {
  width: 0;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  font-size: 16px;
  line-height: 1;
  color: #606266;
  white-space: nowrap;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
  transition: width 0.22s ease, padding 0.22s ease, opacity 0.18s ease;
}
.bg-picker.is-expanded .bg-picker-reset {
  width: 24px;
  padding: 2px 4px;
  opacity: 1;
  pointer-events: auto;
}
.bg-picker-reset:hover {
  color: #303133;
}
@media (prefers-reduced-motion: reduce) {
  .bg-picker, .bg-picker-handle, .bg-picker-body,
  .bg-picker-hue, .bg-picker-thumb, .bg-picker-reset { transition: none; }
}
</style>
