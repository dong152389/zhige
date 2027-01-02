<script setup lang="ts">
/**
 * 管理后台「策略与限流」标签页组件。
 * 管理门户 AI 总开关、附加系统提示词、检索 Top K / 相似度阈值、Agent 推理步数上限、
 * 全文直喂字数上限、多轮问题改写开关以及用户限流与管理员豁免策略。
 */
import { onMounted, reactive, ref } from 'vue'
import { HelpCircle, RefreshCw, Save, Shield, SlidersHorizontal, Sparkles } from 'lucide-vue-next'
import {
  NButton,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NSpin,
  NSwitch,
  NTooltip,
  type FormInst,
  type FormRules,
} from 'naive-ui'
import { getAiSettings, updateAiSettings } from '@/api/ai'
import { ApiError } from '@/api/http'
import { useAiStore } from '@/stores/ai'
import type { AiSettings } from '@/types/ai'
import { toastError, toastSuccess } from '@/utils/feedback'

const aiStore = useAiStore()

const loading = ref(false)
const saving = ref(false)
const formRef = ref<FormInst | null>(null)

const formState = reactive<AiSettings>({
  enabled: true,
  extraSystemPrompt: '',
  topK: 6,
  minSimilarity: 0.35,
  maxAgentSteps: 4,
  directDocMaxChars: 12000,
  enableQueryRewrite: true,
  userRateLimitPerMinute: 10,
  userRateLimitPerDay: 100,
  adminExemptRateLimit: true,
  embeddingRpm: 8,
})

const formRules: FormRules = {
  extraSystemPrompt: [
    { max: 500, message: '附加系统提示词最多 500 个字符', trigger: ['blur', 'input'] },
  ],
  topK: [
    {
      required: true,
      type: 'number',
      min: 1,
      max: 20,
      message: 'Top K 需在 1 到 20 之间',
      trigger: ['blur', 'change'],
    },
  ],
  minSimilarity: [
    {
      required: true,
      type: 'number',
      min: 0,
      max: 1,
      message: '最低相似度阈值需在 0 到 1 之间',
      trigger: ['blur', 'change'],
    },
  ],
  maxAgentSteps: [
    {
      required: true,
      type: 'number',
      min: 1,
      max: 10,
      message: '最大推理步数需在 1 到 10 之间',
      trigger: ['blur', 'change'],
    },
  ],
  directDocMaxChars: [
    {
      required: true,
      type: 'number',
      min: 1000,
      max: 100000,
      message: '全文直喂字数上限需在 1000 到 100000 之间',
      trigger: ['blur', 'change'],
    },
  ],
  userRateLimitPerMinute: [
    {
      required: true,
      type: 'number',
      min: 1,
      max: 120,
      message: '每分钟上限需在 1 到 120 之间',
      trigger: ['blur', 'change'],
    },
  ],
  userRateLimitPerDay: [
    {
      required: true,
      type: 'number',
      min: 1,
      max: 5000,
      message: '每日上限需在 1 到 5000 之间',
      trigger: ['blur', 'change'],
    },
  ],
  embeddingRpm: [
    {
      required: true,
      type: 'number',
      min: 1,
      max: 600,
      message: '向量模型 RPM 上限需在 1 到 600 之间',
      trigger: ['blur', 'change'],
    },
  ],
}

/**
 * 拉取当前 AI 策略与限流配置并回填表单。
 */
async function fetchSettings(): Promise<void> {
  loading.value = true
  try {
    const data = await getAiSettings()
    Object.assign(formState, {
      enabled: data.enabled,
      extraSystemPrompt: data.extraSystemPrompt ?? '',
      topK: data.topK ?? 6,
      minSimilarity: data.minSimilarity ?? 0.35,
      maxAgentSteps: data.maxAgentSteps ?? 4,
      directDocMaxChars: data.directDocMaxChars ?? 12000,
      enableQueryRewrite: data.enableQueryRewrite ?? true,
      userRateLimitPerMinute: data.userRateLimitPerMinute ?? 10,
      userRateLimitPerDay: data.userRateLimitPerDay ?? 100,
      adminExemptRateLimit: data.adminExemptRateLimit ?? true,
      embeddingRpm: data.embeddingRpm ?? 8,
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载 AI 策略设置失败')
  } finally {
    loading.value = false
  }
}

/**
 * 校验并保存 AI 策略与限流设置，保存后立即同步门户端 AI 元信息。
 */
async function handleSave(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  saving.value = true
  try {
    const saved = await updateAiSettings({
      ...formState,
      extraSystemPrompt: formState.extraSystemPrompt.trim(),
    })
    Object.assign(formState, saved)
    void aiStore.fetchMeta(true)
    toastSuccess('AI 策略与限流设置已保存并立即生效')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存策略设置失败')
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void fetchSettings()
})
</script>

<template>
  <NSpin :show="loading">
    <NForm
      ref="formRef"
      :model="formState"
      :rules="formRules"
      label-placement="top"
      :show-require-mark="false"
      class="w-full space-y-6"
      @submit.prevent="handleSave"
    >
      <!-- 1. 功能总开关与提示词 -->
      <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
        <div class="mb-5 flex items-center gap-2.5 border-b border-line-subtle pb-4">
          <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-accent-soft text-accent-text">
            <Sparkles :size="16" />
          </span>
          <div>
            <h3 class="text-[15px] font-semibold text-ink-primary">问答开关与系统指令</h3>
            <p class="text-[12px] text-ink-muted">控制门户右下角 AI 助手是否开放及回答风格约束</p>
          </div>
        </div>

        <div class="mb-5 flex items-center justify-between gap-4 rounded-lg border border-line-subtle bg-subtle px-4 py-3.5">
          <div>
            <div class="text-[13.5px] font-medium text-ink-primary">启用知阁 AI 知识库问答（ai.enabled）</div>
            <div class="mt-0.5 text-[12px] text-ink-muted">
              关闭后门户阅读端将隐藏 AI 浮动入口与抽屉，并拒绝新对话请求
            </div>
          </div>
          <NSwitch v-model:value="formState.enabled" />
        </div>

        <NFormItem
          path="extraSystemPrompt"
          label="附加系统提示词指令（最多 500 字，可选）"
          :show-feedback="false"
        >
          <NInput
            v-model:value="formState.extraSystemPrompt"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-count
            placeholder="例如：回答尽量简洁结构化，优先给出 Java 25 与 Spring Boot 4 示例代码，并在不确定时明确说明。"
          />
        </NFormItem>
      </section>

      <!-- 2. 检索与 Agent 推理策略 -->
      <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
        <div class="mb-5 flex items-center gap-2.5 border-b border-line-subtle pb-4">
          <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-accent-soft text-accent-text">
            <SlidersHorizontal :size="16" />
          </span>
          <div>
            <h3 class="text-[15px] font-semibold text-ink-primary">检索与推理参数</h3>
            <p class="text-[12px] text-ink-muted">调节知识库召回精度、全文直喂上限与 Agent 推理步数</p>
          </div>
        </div>

        <div class="grid grid-cols-1 gap-x-5 sm:grid-cols-2">
          <NFormItem path="topK" label="检索召回数量（Top K）">
            <NInputNumber v-model:value="formState.topK" :min="1" :max="20" class="w-full" />
          </NFormItem>
          <NFormItem path="minSimilarity" label="最低相似度阈值（0 ~ 1）">
            <NInputNumber
              v-model:value="formState.minSimilarity"
              :min="0"
              :max="1"
              :step="0.05"
              class="w-full"
            />
          </NFormItem>
          <NFormItem path="maxAgentSteps" label="最大 Agent 推理步数">
            <NInputNumber
              v-model:value="formState.maxAgentSteps"
              :min="1"
              :max="10"
              class="w-full"
            />
          </NFormItem>
          <NFormItem path="directDocMaxChars" label="当前文章全文直喂字数上限">
            <NInputNumber
              v-model:value="formState.directDocMaxChars"
              :min="1000"
              :max="100000"
              :step="1000"
              class="w-full"
            />
          </NFormItem>
        </div>

        <div class="mt-1 flex items-center justify-between gap-4 rounded-lg border border-line-subtle bg-subtle px-4 py-3.5">
          <div>
            <div class="text-[13.5px] font-medium text-ink-primary">开启多轮问题改写</div>
            <div class="mt-0.5 text-[12px] text-ink-muted">
              在多轮对话中自动结合上下文将指代问题改写为独立检索查询，提升召回准确度
            </div>
          </div>
          <NSwitch v-model:value="formState.enableQueryRewrite" />
        </div>
      </section>

      <!-- 3. 限流策略 -->
      <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
        <div class="mb-5 flex items-center gap-2.5 border-b border-line-subtle pb-4">
          <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-muted text-ink-secondary">
            <Shield :size="16" />
          </span>
          <div>
            <h3 class="text-[15px] font-semibold text-ink-primary">提问频次与向量限流</h3>
            <p class="text-[12px] text-ink-muted">防止异常高频调用导致 Token 费用激增或触发上游 429 限流</p>
          </div>
        </div>

        <div class="grid grid-cols-1 gap-x-5 sm:grid-cols-3">
          <NFormItem path="userRateLimitPerMinute" label="普通用户每分钟提问上限">
            <NInputNumber
              v-model:value="formState.userRateLimitPerMinute"
              :min="1"
              :max="120"
              class="w-full"
            />
          </NFormItem>
          <NFormItem path="userRateLimitPerDay" label="普通用户每日提问上限">
            <NInputNumber
              v-model:value="formState.userRateLimitPerDay"
              :min="1"
              :max="5000"
              class="w-full"
            />
          </NFormItem>
          <NFormItem path="embeddingRpm">
            <template #label>
              <span class="inline-flex items-center gap-1">
                <span>向量模型节流（RPM）</span>
                <NTooltip trigger="hover">
                  <template #trigger>
                    <HelpCircle :size="13" class="cursor-help text-ink-faint" />
                  </template>
                  例如上游限制 RPM=10 时建议填 8，为在线检索留出余量并避免触发 HTTP 429
                </NTooltip>
              </span>
            </template>
            <NInputNumber
              v-model:value="formState.embeddingRpm"
              :min="1"
              :max="600"
              class="w-full"
            />
          </NFormItem>
        </div>

        <div class="mt-1 flex items-center justify-between gap-4 rounded-lg border border-line-subtle bg-subtle px-4 py-3.5">
          <div>
            <div class="text-[13.5px] font-medium text-ink-primary">管理员豁免提问限流</div>
            <div class="mt-0.5 text-[12px] text-ink-muted">
              开启后站长管理员账号不受上述每分钟与每日次数限制
            </div>
          </div>
          <NSwitch v-model:value="formState.adminExemptRateLimit" />
        </div>
      </section>

      <div class="flex items-center justify-end gap-2.5 pt-1">
        <NButton secondary :loading="loading" @click="fetchSettings">
          <template #icon><RefreshCw :size="13.5" /></template>
          重新加载
        </NButton>
        <NButton type="primary" :loading="saving" attr-type="submit">
          <template #icon><Save :size="14" /></template>
          保存策略与限流设置
        </NButton>
      </div>
    </NForm>
  </NSpin>
</template>
