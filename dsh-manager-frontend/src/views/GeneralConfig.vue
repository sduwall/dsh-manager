<script setup lang="ts">
/**
 * 管控端「通用配置」：面向配置量规模化的按需读写。
 *
 * - 先拉 /blocks/meta 轻量块清单，展开某个块才加载该块配置项，块内再分页，避免一次渲染上万个控件；
 * - 搜索走服务端内存过滤，不查 DB；中文显示名由前端换算成 code 一并传入，块名命中返回整块；
 * - 每个块独立保存（只 PATCH 本块脏字段、翻页前的修改也算），顶部「保存全部变更」标出总数；
 *   服务端只写变化行、自增版本并写 tbl_dict_his 行级历史；
 * - 「变更历史」展示每个版本的旧值 / 新值 / 操作人 / 时间，可按版本撤销（回滚也追加历史）。
 *
 * 表结构：tbl_dict 11 列不变，dict_type_name 分块、dict_type_code 为配置名、dict_value 为配置值。
 * 控件显示名 / 类型 / 范围 / 下拉选项由 GENERAL_SCHEMA 按 code 内置，未登记的项降级为文本框。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  AUTH_PERMIT_PATHS_KEY,
  DEFAULT_GENERAL_SETTING,
  FEEDBACK_ATTACHMENT_DIR_KEY,
  GENERAL_SCHEMA,
  MAX_DICT_VALUE_LENGTH,
  SECURITY_BLOCK_TITLE,
  getGeneralBlockMeta,
  getGeneralBlocks,
  getGeneralChanges,
  rollbackGeneralSetting,
  schemaFor,
  normalizePageSizeOptions,
  validatePageSizeOptions,
  type BlockMeta,
  type DictBlock,
  type DictChange,
  type DictItem,
} from '@/api/generalSetting'
import { useGeneralSettingStore } from '@/stores/generalSetting'
import DictControl from '@/components/DictControl.vue'

const PAGE_SIZE = 50
const general = useGeneralSettingStore()
const loading = ref(false)
const saving = ref(false)
/** 块级保存中的块 type，避免一个块保存时其它块的按钮一起转圈。 */
const savingBlock = ref('')
const loadFailed = ref(false)
const searching = ref(false)

const blockMetas = ref<BlockMeta[]>([])
const activeBlocks = ref<string[]>([])
/** 已展开块的真实配置项，按需填充。 */
const loadedBlocks = reactive<Record<string, DictBlock[]>>({})
const pageByBlock = reactive<Record<string, number>>({})
const searchResults = ref<DictBlock[]>([])
const keyword = ref('')

/** 所有已加载过的配置项，用于脏字段比对；与是否折叠 / 是否在搜索结果里无关。 */
const allLoadedItems = new Map<string, DictItem>()
const values = reactive<Record<string, string>>({})
const initialValues = reactive<Record<string, string>>({})

const historyVisible = ref(false)
const historyLoading = ref(false)
const changes = ref<DictChange[]>([])

const totalItems = computed(() => blockMetas.value.reduce((sum, m) => sum + (m.count || 0), 0))

/** 「鉴权与安全」块只有放行清单一项，缺块即代表配置表缺行（存量库未跑增量脚本）。 */
const hasSecurityBlock = computed(() =>
  blockMetas.value.some((m) => m.type === SECURITY_BLOCK_TITLE),
)

/** 一个块的全部已加载项（不受分页影响）：保存本块要覆盖翻页前的修改。 */
function payloadFor(items: DictItem[]): Record<string, string> {
  const payload: Record<string, string> = {}
  for (const item of items) {
    const next = String(values[item.key] ?? '')
    const origin = String(initialValues[item.key] ?? '')
    if (next !== origin) payload[item.key] = next
  }
  return payload
}

function dirtyCountOf(items: DictItem[]): number {
  return Object.keys(payloadFor(items)).length
}

/** 所有已加载块的未保存总数：顶部「保存全部」用它明确告知不会漏掉其它块。 */
const totalDirty = computed(() => Object.keys(currentPayload()).length)
const dirtyBlockTitles = computed(() => {
  const titles: string[] = []
  const seen = new Set<string>()
  const scan = (list: DictBlock[]) => {
    for (const b of list) {
      if (seen.has(b.type)) continue
      seen.add(b.type)
      if (dirtyCountOf(b.items) > 0) titles.push(b.title)
    }
  }
  for (const list of Object.values(loadedBlocks)) scan(list)
  scan(searchResults.value)
  return titles
})

const groupedChanges = computed(() => {
  const map = new Map<number, DictChange[]>()
  for (const c of changes.value) {
    if (!map.has(c.version)) map.set(c.version, [])
    map.get(c.version)!.push(c)
  }
  return Array.from(map, ([version, items]) => ({ version, items }))
})

function mergeItems(list: DictBlock[]): void {
  for (const block of list) {
    for (const item of block.items) {
      allLoadedItems.set(item.key, item)
      if (!(item.key in initialValues)) {
        initialValues[item.key] = item.value
        values[item.key] = item.value
      }
    }
  }
}

function clearLocalState(): void {
  for (const k of Object.keys(loadedBlocks)) delete loadedBlocks[k]
  for (const k of Object.keys(pageByBlock)) delete pageByBlock[k]
  for (const k of Object.keys(values)) delete values[k]
  for (const k of Object.keys(initialValues)) delete initialValues[k]
  allLoadedItems.clear()
  searchResults.value = []
}

async function loadBlock(type: string): Promise<void> {
  if (loadedBlocks[type]) return
  try {
    const list = await getGeneralBlocks(type)
    loadedBlocks[type] = list
    pageByBlock[type] = 1
    mergeItems(list)
  } catch {
    /* 拦截器已提示 */
  }
}

/** 中文显示名只存在于前端 GENERAL_SCHEMA（不落库），命中后把 code 交给服务端一起匹配。 */
function labelMatchedCodes(kw: string): string[] {
  const lower = kw.toLowerCase()
  return Object.entries(GENERAL_SCHEMA)
    .filter(([, schema]) => schema.label.toLowerCase().includes(lower))
    .map(([code]) => code)
}

async function onSearch(): Promise<void> {
  const kw = keyword.value.trim()
  if (!kw) {
    searchResults.value = []
    return
  }
  searching.value = true
  try {
    const list = await getGeneralBlocks(undefined, kw, labelMatchedCodes(kw))
    searchResults.value = list
    mergeItems(list)
  } catch {
    /* 拦截器已提示 */
  } finally {
    searching.value = false
  }
}

let searchTimer: ReturnType<typeof setTimeout> | null = null
watch(keyword, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => void onSearch(), 300)
})

async function reload(): Promise<void> {
  loading.value = true
  loadFailed.value = false
  try {
    await general.load(true)
    blockMetas.value = await getGeneralBlockMeta()
    clearLocalState()
    if (activeBlocks.value.length === 0 && blockMetas.value.length > 0) {
      activeBlocks.value = [blockMetas.value[0].type]
    }
    // 安全块排在最后，折叠时用户很难发现「鉴权放行路径」；默认一并展开。
    if (hasSecurityBlock.value && !activeBlocks.value.includes(SECURITY_BLOCK_TITLE)) {
      activeBlocks.value = [...activeBlocks.value, SECURITY_BLOCK_TITLE]
    }
    for (const type of activeBlocks.value) {
      await loadBlock(type)
    }
    if (keyword.value.trim()) await onSearch()
  } catch {
    loadFailed.value = true
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function onCollapseChange(names: unknown): void {
  const list = Array.isArray(names) ? names.map(String) : []
  for (const name of list) void loadBlock(name)
}

/** 顶部提示条的快捷入口：展开安全块并滚动到它，不用翻到列表最底部去找。 */
async function focusSecurity(): Promise<void> {
  if (!hasSecurityBlock.value) return
  keyword.value = ''
  if (!activeBlocks.value.includes(SECURITY_BLOCK_TITLE)) {
    activeBlocks.value = [...activeBlocks.value, SECURITY_BLOCK_TITLE]
  }
  await loadBlock(SECURITY_BLOCK_TITLE)
  document.getElementById('gc-block-security')
    ?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

function visibleItems(block: DictBlock): DictItem[] {
  const page = pageByBlock[block.type] || 1
  return block.items.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)
}

function onPageChange(type: string, page: number): void {
  pageByBlock[type] = page
}

/** 只提交真正被改过的字段。未展开 / 未加载的块不会被改动，天然不会误提交。 */
function currentPayload(): Record<string, string> {
  const payload: Record<string, string> = {}
  for (const key of allLoadedItems.keys()) {
    const next = String(values[key] ?? '')
    const origin = String(initialValues[key] ?? '')
    if (next !== origin) payload[key] = next
  }
  return payload
}

/** 与后端 GeneralSettingService.save 的约束保持一致，提前给出可读提示。 */
function validate(payload: Record<string, string>): string | null {
  for (const [key, v] of Object.entries(payload)) {
    const schema = schemaFor(key)
    // 放行清单允许留空（= 零豁免、所有接口都需登录），后端 AuthPermitPaths.validate 同样放行空值
    if (v === '' && key !== AUTH_PERMIT_PATHS_KEY && key !== FEEDBACK_ATTACHMENT_DIR_KEY) {
      return `${schema.label} 不能为空`
    }
    if (v.length > MAX_DICT_VALUE_LENGTH) {
      return `${schema.label} 的配置值不能超过 ${MAX_DICT_VALUE_LENGTH} 个字符（dict_value varchar(100)）`
    }
    if (key === FEEDBACK_ATTACHMENT_DIR_KEY && v !== '') {
      // 与后端 validateFeedbackAttachmentDir 保持一致：拦住 .. 路径穿越与连续分隔符
      const normalized = v.replace(/\\/g, '/')
      if (normalized.includes('../') || normalized.endsWith('..') || normalized.includes('/../')) {
        return `${schema.label} 不能包含 .. 路径穿越片段`
      }
      if (normalized.includes('//')) {
        return `${schema.label} 不能包含连续分隔符`
      }
    }
    if (key === AUTH_PERMIT_PATHS_KEY) {
      // 与后端 AuthPermitPaths 的校验规则保持一致，提前拦住 /** 这类会让全站裸奔的误配
      for (const segment of v.split(/[,;\r\n]/)) {
        const p = segment.trim()
        if (!p) continue
        if (!p.startsWith('/') || /\s/.test(p) || p.includes('?') || p.includes('#')
            || p.includes('..') || !/[^/*]/.test(p)) {
          return `鉴权放行路径含非法项「${p}」：需以 / 开头、不含空格/问号/../，且不能是 /** 全局通配`
        }
      }
    }
    if (schema.valueType === 'number' || schema.valueType === 'hue') {
      const n = Number(v)
      if (!Number.isInteger(n)) return `${schema.label} 必须是整数`
      if (schema.min != null && n < schema.min) return `${schema.label} 不能小于 ${schema.min}`
      if (schema.max != null && n > schema.max) return `${schema.label} 不能大于 ${schema.max}`
    }
    if (schema.valueType === 'switch' && v !== 'true' && v !== 'false') {
      return `${schema.label} 只能是 true / false`
    }
    if (schema.valueType === 'select' && schema.options?.length
        && !schema.options.some(o => o.value === v)) {
      return `${schema.label} 的取值不在允许列表中`
    }
    // 多值类配置（如每页候选行数）自带校验函数，返回文案即拦截
    const customError = schema.check?.(v)
    if (customError) return customError
  }
  // 候选行数与「最大每页条数」联动：候选档位不能超过上限，否则用户选了会被后端 400 拒
  const effectiveMax = Number(payload.maxPageSize ?? general.maxPageSize)
  if (Number.isInteger(effectiveMax)) {
    const candidates = payload.pageSize ?? String(values.pageSize ?? DEFAULT_GENERAL_SETTING.pageSize)
    const candidateError = validatePageSizeOptions(candidates, effectiveMax)
    if (candidateError) return `「最大每页条数」是 ${effectiveMax}，${candidateError}`
  }
  return null
}

/**
 * 「最大每页条数」改动会让所有接口的分页上限一起变，属于高影响配置：
 * 保存前必须二次确认；取消则整批不保存（不静默跳过这一项）。
 */
async function confirmMaxPageSize(payload: Record<string, string>): Promise<boolean> {
  if (!('maxPageSize' in payload)) return true
  const next = Number(payload.maxPageSize)
  const prev = general.maxPageSize
  if (next === prev) return true
  const direction = next > prev ? '调大' : '调小'
  try {
    await ElMessageBox.confirm(
      `最大每页条数将从 ${prev} 改为 ${next}（${direction}）。\n`
      + '这是后端分页校验的硬上限，保存后所有列表接口立即按新值生效：'
      + '调小会让超出上限的「每页候选行数」档位失效、历史请求被拒；调大则单页可能返回更多数据，'
      + '列表查询与导出的内存、耗时都会上涨。\n确认修改？',
      '修改最大每页条数',
      { type: 'warning', confirmButtonText: '确认修改', cancelButtonText: '不改了' },
    )
    return true
  } catch {
    return false
  }
}

/**
 * 保存某个块：只提交该块的脏字段（用 block.items 全量，翻页前的修改也算），
 * 其它块已改但未保存的值原样留在内存里，不会被覆盖或丢弃。
 */
async function onSaveBlock(block: DictBlock): Promise<void> {
  const payload = payloadFor(block.items)
  if (Object.keys(payload).length === 0) {
    ElMessage.info('本块没有修改')
    return
  }
  // 候选行数先按数值去重升序规范化，入库与输入框都保持同一顺序
  if ('pageSize' in payload) payload.pageSize = normalizePageSizeOptions(payload.pageSize)
  const error = validate(payload)
  if (error) {
    ElMessage.warning(error)
    return
  }
  if (!(await confirmMaxPageSize(payload))) return
  savingBlock.value = block.type
  try {
    await general.save(payload)
    for (const [key, v] of Object.entries(payload)) {
      values[key] = v
      initialValues[key] = v
    }
    ElMessage.success(`「${block.title}」已保存 ${Object.keys(payload).length} 项变更，其它块的修改仍保留`)
  } catch {
    /* 拦截器已提示 */
  } finally {
    savingBlock.value = ''
  }
}

/** 保存全部：跨块一次提交，按钮上直接标出总数，避免用户以为只保存了当前块。 */
async function onSaveAll(): Promise<void> {
  const payload = currentPayload()
  if (Object.keys(payload).length === 0) {
    ElMessage.info('没有修改任何配置项')
    return
  }
  // 候选行数先按数值去重升序规范化，入库与输入框都保持同一顺序
  if ('pageSize' in payload) payload.pageSize = normalizePageSizeOptions(payload.pageSize)
  const error = validate(payload)
  if (error) {
    ElMessage.warning(error)
    return
  }
  if (!(await confirmMaxPageSize(payload))) return
  saving.value = true
  try {
    await general.save(payload)
    for (const [key, v] of Object.entries(payload)) {
      values[key] = v
      initialValues[key] = v
    }
    ElMessage.success(`已保存全部 ${Object.keys(payload).length} 项变更，各节点按版本即时同步`)
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onReset(): Promise<void> {
  try {
    await ElMessageBox.confirm('把预置的配置项恢复为内置默认值？自定义添加的字典项保持现值。', '提示', {
      type: 'warning',
    })
  } catch {
    return
  }
  const defaults = DEFAULT_GENERAL_SETTING as unknown as Record<string, string>
  const payload: Record<string, string> = {}
  for (const key of allLoadedItems.keys()) {
    if (key in defaults && defaults[key] !== String(values[key] ?? '')) payload[key] = defaults[key]
  }
  if (Object.keys(payload).length === 0) {
    ElMessage.info('预置配置项已是默认值')
    return
  }
  saving.value = true
  try {
    await general.save(payload)
    for (const [key, v] of Object.entries(payload)) {
      values[key] = v
      initialValues[key] = v
    }
    general.clearLocalHue()
    ElMessage.success('已恢复预置默认值')
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onOpenHistory(): Promise<void> {
  historyVisible.value = true
  historyLoading.value = true
  try {
    changes.value = await getGeneralChanges({ limit: 100 })
  } catch {
    /* 拦截器已提示 */
  } finally {
    historyLoading.value = false
  }
}

async function onRollback(version: number): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `撤销版本 ${version} 的这次变更？系统会生成新版本并追加一条 ROLLBACK 历史，不删除任何历史记录。`,
      '确认回滚', { type: 'warning' })
  } catch {
    return
  }
  saving.value = true
  try {
    await rollbackGeneralSetting(version)
    ElMessage.success('已回滚，各节点将按新版本同步')
    await reload()
    await onOpenHistory()
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

function onClearLocalHue(): void {
  general.clearLocalHue()
  ElMessage.success('已清除本浏览器背景色覆盖')
}

onMounted(() => {
  void reload()
})
</script>

<template>
  <div class="gc-page" v-loading="loading">
    <div class="gc-header">
      <div>
        <h2 class="gc-title">通用配置</h2>
        <p class="gc-sub">
          按块懒加载、只提交变更项；配置写入 tbl_dict 后自增版本并记入 tbl_dict_his，
          Redis 广播唤醒各节点，版本探测与全量校对兜底。
        </p>
      </div>
      <div class="gc-actions">
        <el-button @click="reload">重新加载</el-button>
        <el-button @click="onOpenHistory">变更历史</el-button>
        <el-button @click="onReset">恢复默认</el-button>
        <el-button type="primary" :loading="saving" :disabled="totalDirty === 0" @click="onSaveAll">
          保存全部变更{{ totalDirty ? ' (' + totalDirty + ')' : '' }}
        </el-button>
      </div>
    </div>

    <el-alert v-if="loadFailed" type="error" :closable="false" show-icon class="gc-alert">
      <template #title>未能加载配置字典</template>
      请确认 tbl_dict / tbl_dict_version / tbl_dict_his 已建表（手工建库环境需执行 external_docs/sql 下对应脚本），然后重新加载。
    </el-alert>

    <div class="gc-toolbar">
      <el-input v-model="keyword" clearable placeholder="搜索显示名 / 配置名 / 块名 / 配置值" style="width: 320px" />
      <span class="gc-meta">
        共 {{ totalItems }} 项 / {{ blockMetas.length }} 个块 · 当前版本 {{ general.version }}
      </span>
    </div>

    <el-alert v-if="!loading && !hasSecurityBlock" type="warning" :closable="false" show-icon
              class="gc-security-alert">
      <template #title>未找到「鉴权与安全」配置块</template>
      数据库缺少 <code>authPermitAllPaths</code> 配置行：新版本服务启动会自动补齐；若仍看不到，请执行
      <code>external_docs/sql/20261115/auth_permit_all_setting.sql</code> 后点「重新加载」。
    </el-alert>
    <el-alert v-else-if="!loading" type="info" :closable="false" show-icon class="gc-security-alert">
      <template #title>
        鉴权放行路径在下方「鉴权与安全」块中配置
        <el-button link type="primary" size="small" class="gc-security-link" @click="focusSecurity">
          立即定位
        </el-button>
      </template>
      该清单决定哪些接口可匿名访问，默认只放行自助注册；保存后各节点即时生效、无需重启。
    </el-alert>

    <div v-if="totalDirty > 0" class="gc-dirty-tip">
      有 {{ totalDirty }} 项修改尚未保存（{{ dirtyBlockTitles.join('、') }}）：
      可点各块底部的「保存本块」逐块保存，或点右上角「保存全部变更」一次提交。未保存的修改不会丢失。
    </div>

    <template v-if="keyword.trim()">
      <el-empty v-if="!searching && searchResults.length === 0" description="没有匹配的配置项" />
      <el-card v-for="block in searchResults" :key="`search-${block.type}`" shadow="never" class="gc-card">
        <template #header>
          <span class="gc-block-title">{{ block.title }}</span>
          <span class="gc-block-type">匹配 {{ block.items.length }} 项</span>
        </template>
        <el-form label-width="170px" class="gc-form">
          <el-form-item v-for="item in block.items.slice(0, 200)" :key="item.id" :label="schemaFor(item.key).label">
            <div class="gc-control">
              <DictControl v-model="values[item.key]" :schema="schemaFor(item.key)" />
              <div class="gc-item-meta">
                <span v-if="schemaFor(item.key).hint" class="gc-hint">{{ schemaFor(item.key).hint }}</span>
                <span class="gc-code">{{ item.key }}</span>
              </div>
            </div>
          </el-form-item>
        </el-form>
        <div class="gc-block-save">
          <span v-if="dirtyCountOf(block.items)" class="gc-dirty">本块 {{ dirtyCountOf(block.items) }} 项未保存</span>
          <el-button type="primary" size="small"
                     :loading="savingBlock === block.type"
                     :disabled="saving || dirtyCountOf(block.items) === 0"
                     @click="onSaveBlock(block)">
            保存本块{{ dirtyCountOf(block.items) ? ' (' + dirtyCountOf(block.items) + ')' : '' }}
          </el-button>
        </div>
      </el-card>
    </template>

    <el-empty v-else-if="!loading && blockMetas.length === 0" description="暂无配置项，请检查 tbl_dict 字典数据" />

    <el-collapse v-else v-model="activeBlocks" class="gc-collapse" @change="onCollapseChange">
      <el-collapse-item v-for="meta in blockMetas" :key="meta.type" :name="meta.type">
        <template #title>
          <span class="gc-block-title">{{ meta.title }}</span>
          <el-tag v-if="meta.type === SECURITY_BLOCK_TITLE" size="small" type="warning"
                  class="gc-block-badge">安全</el-tag>
          <span class="gc-block-type">{{ meta.count }} 项</span>
        </template>
        <div v-loading="!loadedBlocks[meta.type]" class="gc-block-body"
             :id="meta.type === SECURITY_BLOCK_TITLE ? 'gc-block-security' : undefined">
          <template v-for="block in loadedBlocks[meta.type] || []" :key="block.type">
            <el-form label-width="170px" class="gc-form">
              <el-form-item v-for="item in visibleItems(block)" :key="item.id" :label="schemaFor(item.key).label">
                <div class="gc-control">
                  <DictControl v-model="values[item.key]" :schema="schemaFor(item.key)" />
                  <div class="gc-item-meta">
                    <span v-if="schemaFor(item.key).hint" class="gc-hint">{{ schemaFor(item.key).hint }}</span>
                    <span class="gc-code">{{ item.key }}</span>
                  </div>
                </div>
              </el-form-item>
            </el-form>
            <el-pagination
              v-if="block.items.length > PAGE_SIZE"
              class="gc-pager"
              small
              background
              layout="prev, pager, next, total"
              :total="block.items.length"
              :page-size="PAGE_SIZE"
              :current-page="pageByBlock[block.type] || 1"
              @current-change="(p: number) => onPageChange(block.type, p)"
            />
            <div class="gc-block-save">
              <span v-if="dirtyCountOf(block.items)" class="gc-dirty">本块 {{ dirtyCountOf(block.items) }} 项未保存</span>
              <el-button type="primary" size="small"
                         :loading="savingBlock === block.type"
                         :disabled="saving || dirtyCountOf(block.items) === 0"
                         @click="onSaveBlock(block)">
                保存本块{{ dirtyCountOf(block.items) ? ' (' + dirtyCountOf(block.items) + ')' : '' }}
              </el-button>
            </div>
          </template>
        </div>
      </el-collapse-item>
    </el-collapse>

    <div class="gc-footer">
      <el-button v-if="general.hasLocalHue" size="small" @click="onClearLocalHue">清除本机背景色覆盖</el-button>
      <el-alert type="info" :closable="false" show-icon class="gc-tip">
        <template #title>存储与同步</template>
        配置值存于 <code>tbl_dict</code>（11 列不变），<code>dict_type_name</code> 相同的行归入同一块，
        <code>dict_type_code</code> 是配置名称，<code>dict_value</code> 是配置值（varchar(100)）。
        每次变更写入 <code>tbl_dict_his</code> 保存旧值 / 新值 / 操作人 / 时间，版本号存于 <code>tbl_dict_version</code>。
        各节点只探版本、按版本拉增量，Redis 仅广播版本号与带版本只读快照；DB / Redis 都不可用时用本地文件快照降级启动。
      </el-alert>
    </div>

    <el-dialog v-model="historyVisible" title="配置变更历史" width="960px" top="6vh">
      <div v-loading="historyLoading" class="gc-his">
        <el-empty v-if="!historyLoading && groupedChanges.length === 0" description="暂无变更历史" />
        <div v-for="group in groupedChanges" :key="group.version" class="gc-his-group">
          <div class="gc-his-head">
            <span>版本 {{ group.version }} · {{ group.items.length }} 项变更 · {{ group.items[0].createTime }}</span>
            <el-button size="small" :loading="saving" @click="onRollback(group.version)">撤销此版本</el-button>
          </div>
          <el-table :data="group.items" size="small" border>
            <el-table-column prop="code" label="配置项" width="170" />
            <el-table-column prop="block" label="块" width="120" />
            <el-table-column prop="oldValue" label="变更前" min-width="120" />
            <el-table-column prop="newValue" label="变更后" min-width="120" />
            <el-table-column prop="operation" label="操作" width="110" />
            <el-table-column prop="operator" label="操作人" width="100" />
          </el-table>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 与 TrackConfig / RateLimitConfig / UserManage 等页面保持同一四周留白，避免标题与块列表贴边 */
.gc-page { padding: 16px; }
.gc-header {
  display: flex; align-items: flex-start; justify-content: space-between;
  gap: 16px; margin-bottom: 16px;
}
.gc-title { margin: 0 0 6px; font-size: 20px; font-weight: 600; color: #303133; }
.gc-sub { margin: 0; font-size: 13px; color: #909399; line-height: 1.6; }
.gc-actions { display: flex; gap: 8px; flex: none; flex-wrap: wrap; justify-content: flex-end; }
.gc-toolbar { display: flex; align-items: center; gap: 12px; margin-bottom: 12px; }
.gc-meta { font-size: 12px; color: #909399; }
.gc-card { border-radius: 8px; margin-bottom: 16px; }
/* 块列表包一层白底圆角卡片：标题行、表单、底部操作都不再贴着内容区左右边缘 */
.gc-collapse {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  overflow: hidden;
}
.gc-collapse :deep(.el-collapse-item__header) { padding: 0 16px; }
/* 最后一块与容器底边不叠成双线；展开时仍需与下方表单分隔 */
.gc-collapse :deep(.el-collapse-item:last-child .el-collapse-item__header) { border-bottom-color: transparent; }
.gc-collapse :deep(.el-collapse-item:last-child .el-collapse-item__header.is-active) { border-bottom-color: #ebeef5; }
.gc-collapse :deep(.el-collapse-item:last-child .el-collapse-item__wrap) { border-bottom: none; }
.gc-collapse :deep(.el-collapse-item__content) { padding: 4px 16px 16px; }
.gc-block-title { font-size: 15px; font-weight: 600; color: #303133; }
.gc-block-badge { margin-left: 10px; }
.gc-block-type { margin-left: 10px; font-size: 12px; color: #c0c4cc; }
.gc-block-body { padding: 8px 0 4px; }
.gc-form { padding: 4px 0 0; }
.gc-form :deep(.el-form-item) { margin-bottom: 18px; }
.gc-control { width: 100%; }
.gc-item-meta { display: flex; flex-direction: column; gap: 2px; margin-top: 6px; }
/* 与 DictControl 的 textarea（max-width 560px）对齐，说明文字不会伸出控件、贴到右侧边缘 */
.gc-hint { max-width: 560px; font-size: 12px; color: #909399; line-height: 1.7; }
.gc-code { font-size: 12px; color: #c0c4cc; }
.gc-alert { margin-bottom: 16px; line-height: 1.7; }
.gc-security-alert { margin-bottom: 16px; line-height: 1.7; }
.gc-security-alert code {
  padding: 1px 5px; border-radius: 3px; background: #f0f2f5;
  font-size: 12px; color: #409eff;
}
.gc-security-link { margin-left: 8px; vertical-align: baseline; }
.gc-pager { margin: 8px 0 4px; justify-content: flex-end; }
.gc-dirty-tip {
  margin: 0 0 12px; padding: 8px 12px; border-radius: 6px;
  background: #fdf6ec; border: 1px solid #f5dab1;
  font-size: 12px; color: #b88230; line-height: 1.7;
}
.gc-block-save {
  display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap;
  gap: 12px; margin: 12px 0 2px;
  padding-top: 12px; border-top: 1px solid #ebeef5;
}
.gc-dirty { font-size: 12px; color: #e6a23c; }
.gc-footer { margin-top: 12px; }
.gc-tip { margin-top: 8px; line-height: 1.8; }
.gc-tip code {
  padding: 1px 5px; border-radius: 3px; background: #f0f2f5;
  font-size: 12px; color: #409eff;
}
.gc-his { max-height: 62vh; overflow-y: auto; }
.gc-his-group { margin-bottom: 18px; }
.gc-his-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; margin-bottom: 8px; font-size: 13px; color: #606266;
}
</style>
