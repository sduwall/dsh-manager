<script setup lang="ts">
/**
 * 版本发布/编辑弹窗（设置 - 版本情况）。
 *
 * 业界通用做法：左侧编辑 Markdown 更新内容，右侧实时预览（与展示态一致的三类分节），
 * 底部提供「存草稿 / 立即发布」两种出口；编辑已发布版本不会改写发布时间。
 */
import { computed, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { createRelease, updateRelease } from '@/api/release'
import type { ReleaseNote, ReleaseSavePayload } from '@/types/api'
import { parseReleaseSections, renderInline } from '@/utils/markdown'

/** 三类分节模板，供"插入模板"快捷填充 */
const CONTENT_TEMPLATE = ['## 新增功能', '- ', '', '## 修复', '- ', '', '## 其他变动', '- '].join('\n')

const props = defineProps<{
  modelValue: boolean
  /** 编辑态传入版本；新增传 null */
  release?: ReleaseNote | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'saved'): void
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

/** 分节展示配色：新增=蓝 / 修复=绿 / 其他=橙 */
const SECTION_STYLE: Record<string, { label: string; color: string }> = {
  FEATURE: { label: '新增功能', color: '#2f6cff' },
  FIX: { label: '修复', color: '#67c23a' },
  OTHER: { label: '其他变动', color: '#e6a23c' },
}

const isEdit = computed(() => props.release != null && props.release.id > 0)
const dialogTitle = computed(() => (isEdit.value ? '编辑版本' : '发布新版本'))

const formRef = ref<FormInstance>()
const saving = ref<'draft' | 'publish' | null>(null)

const form = ref<{ version: string; title: string; releaseDate: string; contentMd: string }>({
  version: '',
  title: '',
  releaseDate: '',
  contentMd: '',
})

const rules: FormRules = {
  version: [
    { required: true, message: '请输入版本号', trigger: 'blur' },
    // 与后端 VersionCompareUtil.VERSION_PATTERN 保持一致：预发布后缀仅允许 '-' 分隔（如 1.0.0-beta.1）
    { pattern: /^v?\d+(\.\d+){0,3}(-[0-9A-Za-z.-]+)?$/, message: '版本号格式应为 x.y.z', trigger: 'blur' },
  ],
  contentMd: [{ required: true, message: '请输入更新内容', trigger: 'blur' }],
}

/** 实时预览：与展示态一致的三类分节 */
const previewSections = computed(() => parseReleaseSections(form.value.contentMd))

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    if (props.release) {
      form.value = {
        version: props.release.version ?? '',
        title: props.release.title ?? '',
        releaseDate: props.release.releaseDate ?? '',
        contentMd: props.release.contentMd ?? '',
      }
    } else {
      form.value = { version: '', title: '', releaseDate: '', contentMd: CONTENT_TEMPLATE }
    }
    formRef.value?.clearValidate()
  },
)

function fillTemplate(): void {
  form.value.contentMd = CONTENT_TEMPLATE
}

async function submit(publishNow: boolean): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (valid === false) return

  const payload: ReleaseSavePayload = {
    version: form.value.version.trim(),
    title: form.value.title.trim() || undefined,
    releaseDate: form.value.releaseDate || undefined,
    contentMd: form.value.contentMd,
    publishNow,
  }

  saving.value = publishNow ? 'publish' : 'draft'
  try {
    if (isEdit.value && props.release) {
      await updateRelease(props.release.id, payload)
    } else {
      await createRelease(payload)
    }
    ElMessage.success(publishNow ? '发布成功' : '保存成功')
    emit('saved')
    visible.value = false
  } finally {
    saving.value = null
  }
}
</script>

<template>
  <el-dialog v-model="visible" :title="dialogTitle" width="860px" :close-on-click-modal="false"
             append-to-body>
    <div class="release-edit">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px" class="release-form">
        <el-form-item label="版本号" prop="version">
          <el-input v-model="form.version" placeholder="如 0.3.10" maxlength="32" clearable />
        </el-form-item>
        <el-form-item label="版本标题" prop="title">
          <el-input v-model="form.title" placeholder="选填，如 插件生态与稳定性更新" maxlength="128" clearable />
        </el-form-item>
        <el-form-item label="发布日期" prop="releaseDate">
          <el-date-picker v-model="form.releaseDate" type="date" value-format="YYYY-MM-DD"
                          placeholder="选填，默认取发布当天" style="width: 100%" />
        </el-form-item>
        <el-form-item label="更新内容" prop="contentMd">
          <el-input v-model="form.contentMd" type="textarea" :rows="14" placeholder="支持 Markdown：## 分节标题 + 列表" />
          <div class="template-tip">
            分节约定：<code>## 新增功能</code> / <code>## 修复</code> / <code>## 其他变动</code>
            <el-button link type="primary" @click="fillTemplate">插入模板</el-button>
          </div>
        </el-form-item>
      </el-form>

      <div class="release-preview">
        <div class="preview-title">实时预览</div>
        <div v-if="previewSections.length === 0" class="preview-empty">填写更新内容后在此预览</div>
        <div v-for="section in previewSections" :key="section.key" class="preview-section">
          <div class="section-label" :style="{ color: SECTION_STYLE[section.key].color }">
            {{ section.label }}
          </div>
          <ul class="section-list">
            <li v-for="(item, index) in section.items" :key="index" v-html="renderInline(item)" />
          </ul>
        </div>
      </div>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button :loading="saving === 'draft'" @click="submit(false)">存草稿</el-button>
      <el-button type="primary" :loading="saving === 'publish'" @click="submit(true)">立即发布</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.release-edit {
  display: flex;
  gap: 20px;
}
.release-form {
  flex: 1;
  min-width: 0;
}
.release-preview {
  width: 300px;
  padding: 12px;
  border-radius: 8px;
  background: #f7f9fc;
  max-height: 460px;
  overflow-y: auto;
}
.preview-title {
  margin-bottom: 10px;
  color: #606266;
  font-size: 13px;
  font-weight: 600;
}
.preview-empty {
  color: #c0c4cc;
  font-size: 12px;
}
.preview-section {
  margin-bottom: 12px;
}
.section-label {
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
}
.section-list {
  margin: 0;
  padding-left: 18px;
  color: #303133;
  font-size: 12px;
  line-height: 1.8;
}
.template-tip {
  margin-top: 6px;
  color: #909399;
  font-size: 12px;
}
</style>
