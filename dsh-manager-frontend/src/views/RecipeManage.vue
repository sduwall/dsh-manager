<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createRecipe,
  deleteRecipe,
  listRecipes,
  updateRecipe,
  type RecipeItem,
} from '@/api/recipe'

const loading = ref(false)
const list = ref<RecipeItem[]>([])

async function load() {
  loading.value = true
  try {
    list.value = await listRecipes()
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

// ===== 新增 / 编辑 =====
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  recipeCode: '',
  titleZh: '',
  titleEn: '',
  descZh: '',
  descEn: '',
  suggestedProfile: '',
  sortOrder: 0,
  status: 1,
  bundles: [''] as string[],
})

function resetForm() {
  form.recipeCode = ''
  form.titleZh = ''
  form.titleEn = ''
  form.descZh = ''
  form.descEn = ''
  form.suggestedProfile = ''
  form.sortOrder = 0
  form.status = 1
  form.bundles = ['']
  editingId.value = null
}

function openCreate() {
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: RecipeItem) {
  resetForm()
  editingId.value = row.id
  form.recipeCode = row.recipeCode
  form.titleZh = row.titleZh
  form.titleEn = row.titleEn
  form.descZh = row.descZh ?? ''
  form.descEn = row.descEn ?? ''
  form.suggestedProfile = row.suggestedProfile
  form.sortOrder = row.sortOrder ?? 0
  form.status = row.status ?? 1
  form.bundles = row.bundles?.length ? [...row.bundles] : ['']
  dialogVisible.value = true
}

function addBundle() {
  form.bundles.push('')
}

function removeBundle(index: number) {
  if (form.bundles.length > 1) form.bundles.splice(index, 1)
}

async function submit() {
  if (!form.recipeCode.trim() || !form.titleZh.trim() || !form.titleEn.trim() || !form.suggestedProfile.trim()) {
    ElMessage.warning('配方唯一码、中英标题与建议 Profile 均为必填')
    return
  }
  const bundles = form.bundles.map((b) => b.trim()).filter(Boolean)
  const base = {
    recipeCode: form.recipeCode.trim(),
    titleZh: form.titleZh.trim(),
    titleEn: form.titleEn.trim(),
    descZh: form.descZh.trim(),
    descEn: form.descEn.trim(),
    suggestedProfile: form.suggestedProfile.trim(),
    bundles,
    sortOrder: form.sortOrder,
    status: form.status,
  }
  try {
    if (editingId.value != null) {
      await updateRecipe({ id: editingId.value, ...base })
      ElMessage.success('更新成功')
    } else {
      await createRecipe(base)
      ElMessage.success('新增成功')
    }
    dialogVisible.value = false
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function toggleStatus(row: RecipeItem) {
  const next = row.status === 1 ? 0 : 1
  try {
    await updateRecipe({ ...row, status: next })
    ElMessage.success(next === 1 ? '已上架' : '已下架')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

async function onDelete(row: RecipeItem) {
  try {
    await ElMessageBox.confirm(`确认删除配方「${row.titleZh}」（${row.recipeCode}）？`, '提示', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await deleteRecipe(row.id)
    ElMessage.success('删除成功')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

onMounted(() => void load())
</script>

<template>
  <div>
    <el-card class="page-card">
      <template #header>
        <div class="recipe-manage-head">
          <span>配方广场目录（{{ list.length }}）</span>
          <el-button type="primary" size="small" @click="openCreate">新增配方</el-button>
        </div>
      </template>
      <div class="hint" style="margin-bottom: 10px">
        配方是客户端「配方广场」展示的预配置 profile 模板：建议 Profile 名 + N 个安装包规格。
        仅「上架」的配方会被客户端拉取；修改后客户端重新打开配方广场即可生效（无需发版）。
      </div>
      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="recipeCode" label="配方码" min-width="140" />
        <el-table-column label="标题（中 / 英）" min-width="220">
          <template #default="{ row }">
            <div>{{ row.titleZh }}</div>
            <div class="sub-text">{{ row.titleEn }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="suggestedProfile" label="建议 Profile" min-width="140" />
        <el-table-column label="包含包" min-width="220">
          <template #default="{ row }">
            <template v-if="row.bundles && row.bundles.length">
              <div v-for="b in row.bundles" :key="b" class="bundle-line">{{ b }}</div>
            </template>
            <span v-else class="sub-text">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '上架' : '下架' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="toggleStatus(row)">
              {{ row.status === 1 ? '下架' : '上架' }}
            </el-button>
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editingId != null ? '编辑配方' : '新增配方'" width="640px">
      <el-form label-width="110px">
        <el-form-item label="配方码" required>
          <el-input v-model="form.recipeCode" placeholder="如 web-workbench，唯一" :disabled="editingId != null" />
        </el-form-item>
        <el-form-item label="中文标题" required>
          <el-input v-model="form.titleZh" />
        </el-form-item>
        <el-form-item label="英文标题" required>
          <el-input v-model="form.titleEn" />
        </el-form-item>
        <el-form-item label="中文描述">
          <el-input v-model="form.descZh" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="英文描述">
          <el-input v-model="form.descEn" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="建议 Profile" required>
          <el-input v-model="form.suggestedProfile" placeholder="如 wall-web，导入时用户可改" />
        </el-form-item>
        <el-form-item label="包含包">
          <div class="bundle-editor">
            <div v-for="(_, i) in form.bundles" :key="i" class="bundle-editor-row">
              <el-input v-model="form.bundles[i]" placeholder="pnpm 依赖规格，如 @scope/pkg@1.0.0" />
              <el-button @click="removeBundle(i)" :disabled="form.bundles.length <= 1">删除</el-button>
            </div>
            <el-button size="small" @click="addBundle">+ 添加包</el-button>
          </div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" />
          <div class="hint">数字越小越靠前</div>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 140px">
            <el-option label="上架" :value="1" />
            <el-option label="下架" :value="0" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.recipe-manage-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.5;
}
.sub-text {
  color: #909399;
  font-size: 12px;
}
.bundle-line {
  font-size: 12px;
  line-height: 1.6;
  word-break: break-all;
}
.bundle-editor {
  width: 100%;
}
.bundle-editor-row {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}
</style>
