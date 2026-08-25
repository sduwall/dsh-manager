<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createModel, deleteModel, listModels, updateModel, type ModelSavePayload } from '@/api/model'
import type { EffectivePeriod, EffectivePeriodView, ModelInfo } from '@/types/api'
import { formatTime } from '@/utils/time'
import { usePagination } from '@/composables/usePagination'

/** 模型类型可选项（后端为自由文本，前端限定下拉可选值） */
const MODEL_TYPE_OPTIONS = ['文本', '多模态']

const loading = ref(false)
const list = ref<ModelInfo[]>([])
const filters = reactive<{ displayModelId: string; realModelId: string; modelType?: string }>({
  displayModelId: '',
  realModelId: '',
  modelType: undefined,
})

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

/** 弹窗内编辑态：el-input-number 清空时会置为 undefined，提交前校验兜住 */
interface PeriodDraft {
  startHour?: number
  endHour?: number
}

const form = reactive<{
  displayModelId: string
  realModelId: string
  modelType?: string
  remark: string
  effectivePeriods: PeriodDraft[]
}>({
  displayModelId: '',
  realModelId: '',
  modelType: undefined,
  remark: '',
  effectivePeriods: [],
})

const rules: FormRules = {
  displayModelId: [
    { required: true, message: '请输入显示模型ID', trigger: 'blur' },
    { max: 128, message: '长度不能超过 128', trigger: 'blur' },
  ],
  realModelId: [
    { required: true, message: '请输入真实模型ID', trigger: 'blur' },
    { max: 128, message: '长度不能超过 128', trigger: 'blur' },
  ],
  remark: [{ max: 512, message: '长度不能超过 512', trigger: 'blur' }],
}

const dialogTitle = computed(() => (editingId.value == null ? '新增模型' : '编辑模型'))

const { page, size, total, load, handleSizeChange, handleCurrentChange } = usePagination(async (p, s) => {
  loading.value = true
  try {
    const res = await listModels({
      page: p,
      size: s,
      displayModelId: filters.displayModelId || undefined,
      realModelId: filters.realModelId || undefined,
      modelType: filters.modelType || undefined,
    })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
})

onMounted(() => void load())

function onSearch() {
  page.value = 1
  void load()
}

function onReset() {
  filters.displayModelId = ''
  filters.realModelId = ''
  filters.modelType = undefined
  onSearch()
}

/** 生效时间区间展示：空表示全天生效；服务端已返回带分钟的字符串（左闭右开）。 */
function formatPeriods(periods?: EffectivePeriodView[]): string {
  if (periods == null || periods.length === 0) return '全天生效'
  return periods.map((it) => `${it.startHour}~${it.endHour}`).join('，')
}

/** 出参小时字符串（如 `1:00`）解析为整数小时，供 el-input-number 回填。 */
function parseHour(hour: string): number | undefined {
  const value = Number.parseInt(hour, 10)
  return Number.isNaN(value) ? undefined : value
}

function openCreate() {
  editingId.value = null
  form.displayModelId = ''
  form.realModelId = ''
  form.modelType = undefined
  form.remark = ''
  form.effectivePeriods = []
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(row: ModelInfo) {
  editingId.value = row.id
  form.displayModelId = row.displayModelId
  form.realModelId = row.realModelId
  form.modelType = row.modelType ?? undefined
  form.remark = row.remark ?? ''
  form.effectivePeriods = (row.effectivePeriods ?? []).map((it) => ({
    startHour: parseHour(it.startHour),
    endHour: parseHour(it.endHour),
  }))
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function addPeriod() {
  form.effectivePeriods.push({ startHour: 0, endHour: 24 })
}

function removePeriod(index: number) {
  form.effectivePeriods.splice(index, 1)
}

/** 提交前的区间本地校验：越界、起止大小、重叠（与后端一致，尽早反馈）。校验通过返回规整后的区间。 */
function validatePeriods(): { error?: string; periods: EffectivePeriod[] } {
  const periods: EffectivePeriod[] = []
  for (const it of form.effectivePeriods) {
    if (it.startHour == null || it.endHour == null) {
      return { error: '生效时间区间的起止小时不能为空', periods }
    }
    if (it.startHour < 0 || it.startHour > 23) {
      return { error: '生效时间区间的起始小时必须在 0~23 之间', periods }
    }
    if (it.endHour < 1 || it.endHour > 24) {
      return { error: '生效时间区间的结束小时必须在 1~24 之间', periods }
    }
    if (it.startHour >= it.endHour) {
      return { error: `生效时间区间起始小时必须小于结束小时：${it.startHour}-${it.endHour}`, periods }
    }
    periods.push({ startHour: it.startHour, endHour: it.endHour })
  }
  const sorted = [...periods].sort((a, b) => a.startHour - b.startHour)
  for (let i = 1; i < sorted.length; i += 1) {
    const prev = sorted[i - 1]
    const cur = sorted[i]
    // 左闭右开，prev.endHour === cur.startHour 视为相邻不重叠
    if (cur.startHour < prev.endHour) {
      return {
        error: `生效时间区间存在重叠：${prev.startHour}-${prev.endHour} 与 ${cur.startHour}-${cur.endHour}`,
        periods,
      }
    }
  }
  return { periods }
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return

  const { error, periods } = validatePeriods()
  if (error != null) {
    ElMessage.warning(error)
    return
  }

  const payload: ModelSavePayload = {
    displayModelId: form.displayModelId.trim(),
    realModelId: form.realModelId.trim(),
    modelType: form.modelType || undefined,
    effectivePeriods: periods,
    remark: form.remark || undefined,
  }

  submitting.value = true
  try {
    if (editingId.value == null) {
      await createModel(payload)
      ElMessage.success('新增成功')
    } else {
      await updateModel(editingId.value, payload)
      ElMessage.success('保存成功')
    }
    dialogVisible.value = false
    void load()
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: ModelInfo) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除模型「${row.displayModelId}」？删除后该模型将不再对外生效。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (confirmed === false) return

  await deleteModel(row.id)
  ElMessage.success('删除成功')
  // 删除末页最后一条时回退一页，避免停留在空页
  if (list.value.length === 1 && page.value > 1) {
    page.value -= 1
  }
  void load()
}
</script>

<template>
  <div>
    <el-card class="page-card">
      <div class="filter-bar">
        <el-input v-model="filters.displayModelId" placeholder="显示模型ID" clearable style="width: 180px"
                  @keyup.enter="onSearch" />
        <el-input v-model="filters.realModelId" placeholder="真实模型ID" clearable style="width: 180px"
                  @keyup.enter="onSearch" />
        <el-select v-model="filters.modelType" placeholder="模型类型" clearable style="width: 140px"
                   @change="onSearch">
          <el-option v-for="item in MODEL_TYPE_OPTIONS" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button type="primary" :loading="loading" @click="onSearch">查询</el-button>
        <el-button @click="onReset">重置</el-button>
        <el-button type="success" :icon="Plus" @click="openCreate">新增模型</el-button>
      </div>
    </el-card>

    <el-card class="page-card">
      <template #header>模型列表（{{ total }}）</template>
      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column prop="displayModelId" label="显示模型ID" min-width="180" show-overflow-tooltip />
        <el-table-column prop="realModelId" label="真实模型ID" min-width="180" show-overflow-tooltip />
        <el-table-column label="模型类型" min-width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.modelType ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="生效时间" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ formatPeriods(row.effectivePeriods) }}</template>
        </el-table-column>
        <el-table-column label="备注" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="创建人" min-width="100">
          <template #default="{ row }">{{ row.createBy ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="更新人" min-width="100">
          <template #default="{ row }">{{ row.updateBy ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="170">
          <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        style="margin-top: 12px; justify-content: flex-end"
        @size-change="handleSizeChange"
        @current-change="handleCurrentChange"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="620px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="显示模型ID" prop="displayModelId">
          <el-input v-model="form.displayModelId" placeholder="对外暴露给客户端的模型ID" clearable />
        </el-form-item>
        <el-form-item label="真实模型ID" prop="realModelId">
          <el-input v-model="form.realModelId" placeholder="实际路由到的模型ID" clearable />
        </el-form-item>
        <el-form-item label="模型类型" prop="modelType">
          <el-select v-model="form.modelType" placeholder="选填，请选择模型类型" clearable style="width: 100%">
            <el-option v-for="item in MODEL_TYPE_OPTIONS" :key="item" :label="item" :value="item" />
          </el-select>
        </el-form-item>
        <el-form-item label="生效时间">
          <div class="period-editor">
            <div v-for="(item, index) in form.effectivePeriods" :key="index" class="period-row">
              <el-input-number v-model="item.startHour" :min="0" :max="23" controls-position="right"
                               style="width: 110px" />
              <span class="period-sep">至</span>
              <el-input-number v-model="item.endHour" :min="1" :max="24" controls-position="right"
                               style="width: 110px" />
              <span class="period-hint">时（每天）</span>
              <el-button link type="danger" @click="removePeriod(index)">删除</el-button>
            </div>
            <el-button link type="primary" :icon="Plus" @click="addPeriod">添加区间</el-button>
            <div class="period-tip">
              不添加区间表示全天生效；区间为每天的小时范围，左闭右开（起始 0~23，结束 1~24），
              如 1 至 4 表示 1:00~3:59 生效、4 点起不生效；多个区间不可重叠。
            </div>
          </div>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="选填" maxlength="512"
                    show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.period-editor {
  width: 100%;
}
.period-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.period-sep,
.period-hint {
  color: #606266;
  font-size: 13px;
}
.period-tip {
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}
</style>
