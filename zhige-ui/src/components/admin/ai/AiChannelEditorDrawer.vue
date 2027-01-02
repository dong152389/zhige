<script setup lang="ts">
/**
 * New-API 风格 AI 渠道新建与编辑抽屉组件。
 * 支持供应商预设一键填充、上游 `/models`（含 Ollama `/api/tags`）实时拉取模型、
 * 搜索筛选批量勾选、手动添加自定义模型以及单模型用途/推理/默认/高级参数精细调整。
 */
import { computed, reactive, ref, watch } from 'vue'
import {
  NButton,
  NCheckbox,
  NDrawer,
  NDrawerContent,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NPopconfirm,
  NSelect,
  NSwitch,
  NTooltip,
  type FormInst,
  type FormRules,
} from 'naive-ui'
import {
  Brain,
  Check,
  ChevronDown,
  ChevronUp,
  CloudDownload,
  Plus,
  Search,
  Settings2,
  Sparkles,
  Star,
  X,
} from 'lucide-vue-next'
import { fetchRemoteAiModels, lookupAiModelCatalog, saveAiChannel } from '@/api/ai'
import { ApiError } from '@/api/http'
import {
  AI_PROVIDER_PRESETS,
  type AiChannel,
  type AiModelType,
  type AiProviderPreset,
  type AiRemoteModelItem,
  type AiRemoteModelsFetchResult,
} from '@/types/ai'
import { toastError, toastSuccess } from '@/utils/feedback'

/** 抽屉组件入参 */
interface Props {
  /** 是否显示抽屉 */
  show: boolean
  /** 编辑目标渠道；为 null 时表示新建渠道 */
  channel: AiChannel | null
  /** 打开抽屉后是否自动触发一次远程模型拉取 */
  autoFetch?: boolean
}

/** 表单内单条挂载模型的可编辑状态 */
interface EditableChannelModel {
  localKey: string
  id?: string | null
  name: string
  modelName: string
  modelType: AiModelType
  enabled: boolean
  isDefault: boolean
  supportsReasoning: boolean
  contextWindow: number | null
  maxTokens: number | null
  temperature: number | null
  embeddingDimensions: number | null
  remark: string
}

/** 渠道表单主状态 */
interface ChannelFormState {
  name: string
  provider: string
  baseUrl: string
  apiKey: string
  clearApiKey: boolean
  enabled: boolean
  remark: string
}

const props = withDefaults(defineProps<Props>(), {
  autoFetch: false,
})

const emit = defineEmits<{
  'update:show': [value: boolean]
  saved: [channel: AiChannel]
}>()

const formRef = ref<FormInst | null>(null)
const submitting = ref(false)
const fetchingModels = ref(false)
const enrichingSpecs = ref(false)
const remoteResult = ref<AiRemoteModelsFetchResult | null>(null)
const remoteError = ref('')
const remotePanelExpanded = ref(true)
const remoteKeyword = ref('')
const remoteTypeFilter = ref<'ALL' | AiModelType>('ALL')
const manualModelInput = ref('')
const selectedSearch = ref('')
const expandedAdvancedKeys = reactive<Record<string, boolean>>({})

const formState = reactive<ChannelFormState>(createEmptyForm())
const selectedModels = ref<EditableChannelModel[]>([])

let localKeySeed = 0

/** 是否处于编辑已有渠道状态 */
const isEditing = computed(() => props.channel !== null)

/** 供应商下拉选项 */
const providerSelectOptions = AI_PROVIDER_PRESETS.map((item) => ({
  label: item.label,
  value: item.key,
}))

/** 模型用途下拉选项 */
const modelTypeOptions: Array<{ label: string; value: AiModelType }> = [
  { label: '对话 Chat', value: 'CHAT' },
  { label: '向量 Embedding', value: 'EMBEDDING' },
  { label: '重排 Rerank', value: 'RERANK' },
]

/** 表单校验规则 */
const formRules: FormRules = {
  name: [
    {
      required: true,
      message: '请输入渠道名称',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    { max: 64, message: '渠道名称不能超过 64 个字符', trigger: ['blur', 'input'] },
  ],
  baseUrl: [
    {
      required: true,
      message: '请输入 OpenAI 兼容接口 Base URL',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule, value: string) => {
        const trimmed = (value ?? '').trim()
        if (!trimmed) return true
        if (!/^https?:\/\//i.test(trimmed)) {
          return new Error('接口地址须以 http:// 或 https:// 开头')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

/** 当前已选模型标识集合（用于拉取列表中快速高亮勾选态） */
const selectedModelNameSet = computed(
  () => new Set(selectedModels.value.map((item) => item.modelName)),
)

/** 过滤后的上游拉取模型列表 */
const filteredRemoteModels = computed<AiRemoteModelItem[]>(() => {
  const list = remoteResult.value?.models ?? []
  const kw = remoteKeyword.value.trim().toLowerCase()
  return list.filter((item) => {
    if (remoteTypeFilter.value !== 'ALL' && item.suggestedType !== remoteTypeFilter.value) {
      return false
    }
    if (!kw) return true
    return (
      item.id.toLowerCase().includes(kw) ||
      (item.ownedBy ?? '').toLowerCase().includes(kw)
    )
  })
})

/** 拉取结果中各推断用途的数量统计 */
const remoteTypeCounts = computed<Record<'ALL' | AiModelType, number>>(() => {
  const list = remoteResult.value?.models ?? []
  let chat = 0
  let emb = 0
  let rerank = 0
  for (const item of list) {
    if (item.suggestedType === 'EMBEDDING') emb++
    else if (item.suggestedType === 'RERANK') rerank++
    else chat++
  }
  return { ALL: list.length, CHAT: chat, EMBEDDING: emb, RERANK: rerank }
})

/** 已选模型按关键词筛选后的视图列表 */
const filteredSelectedModels = computed<EditableChannelModel[]>(() => {
  const kw = selectedSearch.value.trim().toLowerCase()
  if (!kw) return selectedModels.value
  return selectedModels.value.filter(
    (item) =>
      item.modelName.toLowerCase().includes(kw) ||
      item.name.toLowerCase().includes(kw),
  )
})

/** 已选模型各用途数量汇总 */
const selectedSummary = computed(() => {
  let chat = 0
  let embedding = 0
  let rerank = 0
  for (const item of selectedModels.value) {
    if (item.modelType === 'EMBEDDING') embedding++
    else if (item.modelType === 'RERANK') rerank++
    else chat++
  }
  return { total: selectedModels.value.length, chat, embedding, rerank }
})

/**
 * 构建空白渠道表单默认对象。
 *
 * @returns 初始化表单对象
 */
function createEmptyForm(): ChannelFormState {
  return {
    name: '',
    provider: 'custom',
    baseUrl: '',
    apiKey: '',
    clearApiKey: false,
    enabled: true,
    remark: '',
  }
}

/**
 * 生成组件内唯一的模型行渲染键。
 *
 * @returns 唯一键字符串
 */
function nextLocalKey(): string {
  localKeySeed += 1
  return `ch-model-${localKeySeed}`
}

/**
 * 按模型名称关键词在前端推断用途（用于手动输入自定义模型时自动分类）。
 *
 * @param modelId 模型标识名称
 * @returns 推断出的用途枚举
 */
function inferModelTypeLocal(modelId: string): AiModelType {
  const lower = modelId.toLowerCase()
  if (lower.includes('rerank') || lower.includes('bge-reranker') || lower.includes('cohere-rerank')) {
    return 'RERANK'
  }
  if (
    lower.includes('embedding') ||
    lower.includes('embed') ||
    lower.includes('bge-m3') ||
    lower.includes('bge-large') ||
    lower.includes('bge-base') ||
    lower.includes('bge-small') ||
    lower.includes('m3e-')
  ) {
    return 'EMBEDDING'
  }
  return 'CHAT'
}

/**
 * 按模型名称关键词在前端推断是否支持推理思考过程。
 *
 * @param modelId 模型标识名称
 * @returns 是否建议开启推理标识
 */
function inferReasoningLocal(modelId: string): boolean {
  const lower = modelId.toLowerCase()
  return (
    lower.includes('deepseek-r1') ||
    lower.includes('reasoner') ||
    lower.includes('thinking') ||
    lower.includes('qwq') ||
    lower.includes('qvq') ||
    lower.includes('glm-z1') ||
    lower === 'o1' ||
    lower.startsWith('o1-') ||
    lower === 'o3' ||
    lower.startsWith('o3-') ||
    lower.startsWith('o4-')
  )
}

/**
 * 根据当前抽屉 props 初始化表单状态与已选模型清单。
 */
function initDrawerState(): void {
  remoteResult.value = null
  remoteError.value = ''
  remoteKeyword.value = ''
  remoteTypeFilter.value = 'ALL'
  remotePanelExpanded.value = true
  manualModelInput.value = ''
  selectedSearch.value = ''
  for (const key of Object.keys(expandedAdvancedKeys)) {
    delete expandedAdvancedKeys[key]
  }

  if (props.channel) {
    const ch = props.channel
    Object.assign(formState, {
      name: ch.name,
      provider: ch.provider || 'custom',
      baseUrl: ch.baseUrl,
      apiKey: '',
      clearApiKey: false,
      enabled: ch.enabled,
      remark: ch.remark ?? '',
    })
    selectedModels.value = ch.models.map((m) => ({
      localKey: nextLocalKey(),
      id: m.id,
      name: m.name || m.modelName,
      modelName: m.modelName,
      modelType: m.modelType,
      enabled: m.enabled,
      isDefault: m.isDefault,
      supportsReasoning: m.supportsReasoning,
      contextWindow: m.contextWindow ?? null,
      maxTokens: m.maxTokens ?? 4096,
      temperature: m.temperature ?? 0.3,
      embeddingDimensions: m.embeddingDimensions ?? null,
      remark: m.remark ?? '',
    }))
  } else {
    Object.assign(formState, createEmptyForm())
    selectedModels.value = []
  }
}

/**
 * 应用供应商快捷预设，一键填充协议标识、Base URL 与新建态默认名称。
 *
 * @param preset 供应商预设配置
 */
function applyProviderPreset(preset: AiProviderPreset): void {
  formState.provider = preset.key
  if (preset.baseUrl) {
    formState.baseUrl = preset.baseUrl
  }
  if (!isEditing.value && (!formState.name.trim() || AI_PROVIDER_PRESETS.some((p) => p.label === formState.name.trim()))) {
    formState.name = preset.key === 'custom' ? '' : preset.label
  }
}

/**
 * 一键填入当前所选供应商预设对应的推荐模型（Chat / Embedding / Rerank）。
 */
function fillPresetRecommendedModels(): void {
  const preset = AI_PROVIDER_PRESETS.find((item) => item.key === formState.provider)
  if (!preset) return
  const candidates: Array<{ modelName: string; modelType: AiModelType }> = []
  if (preset.defaultChatModel) {
    candidates.push({ modelName: preset.defaultChatModel, modelType: 'CHAT' })
  }
  if (preset.defaultEmbeddingModel) {
    candidates.push({ modelName: preset.defaultEmbeddingModel, modelType: 'EMBEDDING' })
  }
  if (preset.defaultRerankModel) {
    candidates.push({ modelName: preset.defaultRerankModel, modelType: 'RERANK' })
  }
  if (candidates.length === 0) {
    toastError('当前预设暂无默认推荐模型，请点击「拉取模型」或手动输入')
    return
  }
  let added = 0
  const addedChatNames: string[] = []
  for (const item of candidates) {
    if (addModelItem(item.modelName, item.modelType, inferReasoningLocal(item.modelName))) {
      added++
      if (item.modelType === 'CHAT') {
        addedChatNames.push(item.modelName)
      }
    }
  }
  if (added > 0) {
    toastSuccess(`已填入 ${added} 个推荐模型`)
    if (addedChatNames.length > 0) {
      void enrichSelectedModelsFromCatalog(addedChatNames, false)
    }
  }
}

/**
 * 向已选模型列表追加单个模型条目（已存在相同用途与模型 ID 时自动去重）。
 *
 * @param modelName         模型标识 ID
 * @param modelType         模型用途
 * @param supportsReasoning 是否默认开启推理标识
 * @param specOverride      可选来自模型元数据库缓存的上下文长度与最大输出 Token
 * @returns 是否实际新增
 */
function addModelItem(
  modelName: string,
  modelType: AiModelType,
  supportsReasoning: boolean,
  specOverride?: { contextWindow?: number | null; maxTokens?: number | null },
): boolean {
  const cleanId = modelName.trim()
  if (!cleanId) return false
  const exists = selectedModels.value.some(
    (item) => item.modelName === cleanId && item.modelType === modelType,
  )
  if (exists) return false

  selectedModels.value.push({
    localKey: nextLocalKey(),
    id: null,
    name: cleanId.slice(0, 64),
    modelName: cleanId,
    modelType,
    enabled: true,
    isDefault: false,
    supportsReasoning: modelType === 'CHAT' && supportsReasoning,
    contextWindow: modelType === 'CHAT' ? (specOverride?.contextWindow ?? null) : null,
    maxTokens: modelType === 'CHAT' ? (specOverride?.maxTokens ?? 4096) : null,
    temperature: modelType === 'CHAT' ? 0.3 : null,
    embeddingDimensions: null,
    remark: '',
  })
  return true
}

/**
 * 点击远程模型芯片时在已选列表中勾选或取消勾选（自动带入元数据库匹配到的上下文长度与最大输出）。
 *
 * @param item 上游拉取到的模型元数据
 */
function toggleRemoteModelSelection(item: AiRemoteModelItem): void {
  const existingIdx = selectedModels.value.findIndex((m) => m.modelName === item.id)
  if (existingIdx >= 0) {
    selectedModels.value.splice(existingIdx, 1)
  } else {
    addModelItem(item.id, item.suggestedType, item.suggestedReasoning, {
      contextWindow: item.contextWindow ?? null,
      maxTokens: item.maxTokens ?? null,
    })
  }
}

/**
 * 全选当前筛选条件命中的所有拉取模型。
 */
function selectAllFilteredRemote(): void {
  let added = 0
  for (const item of filteredRemoteModels.value) {
    if (!selectedModelNameSet.value.has(item.id)) {
      if (
        addModelItem(item.id, item.suggestedType, item.suggestedReasoning, {
          contextWindow: item.contextWindow ?? null,
          maxTokens: item.maxTokens ?? null,
        })
      ) {
        added++
      }
    }
  }
  if (added > 0) {
    toastSuccess(`已勾选添加 ${added} 个模型`)
  }
}

/**
 * 取消勾选当前筛选条件命中的所有拉取模型。
 */
function unselectAllFilteredRemote(): void {
  const filteredIds = new Set(filteredRemoteModels.value.map((item) => item.id))
  selectedModels.value = selectedModels.value.filter((item) => !filteredIds.has(item.modelName))
}

/**
 * 手动输入一个或多个（逗号/换行分隔）自定义模型 ID 并加入已选列表，随后静默查本地模型库自动补齐参数。
 */
function handleManualAddModels(): void {
  const raw = manualModelInput.value.trim()
  if (!raw) return
  const tokens = raw
    .split(/[\n,，]+/)
    .map((s) => s.trim())
    .filter(Boolean)
  let added = 0
  const addedChatNames: string[] = []
  for (const token of tokens) {
    const inferredType = inferModelTypeLocal(token)
    if (addModelItem(token, inferredType, inferReasoningLocal(token))) {
      added++
      if (inferredType === 'CHAT') {
        addedChatNames.push(token)
      }
    }
  }
  manualModelInput.value = ''
  if (added > 0) {
    toastSuccess(`已添加 ${added} 个自定义模型`)
    if (addedChatNames.length > 0) {
      void enrichSelectedModelsFromCatalog(addedChatNames, false)
    }
  } else {
    toastError('输入的模型已在当前渠道列表中')
  }
}

/**
 * 从后端本地缓存的模型元数据库批量匹配并自动补全上下文窗口、最大输出与推理能力（零外部网络请求）。
 *
 * @param targetModelNames 指定待匹配模型名列表；为空时匹配全部已选 Chat 模型
 * @param showToast        是否弹出补全结果提示
 */
async function enrichSelectedModelsFromCatalog(
  targetModelNames?: string[],
  showToast = true,
): Promise<void> {
  const chatTargets = selectedModels.value.filter(
    (item) =>
      item.modelType === 'CHAT' &&
      (!targetModelNames || targetModelNames.includes(item.modelName)),
  )
  if (chatTargets.length === 0) {
    if (showToast) {
      toastError('当前没有需要补全参数的对话模型')
    }
    return
  }

  enrichingSpecs.value = true
  try {
    const map = await lookupAiModelCatalog({
      provider: formState.provider || 'custom',
      modelNames: chatTargets.map((item) => item.modelName),
    })
    let matchedCount = 0
    for (const item of chatTargets) {
      const hit = map[item.modelName]
      if (!hit) continue
      matchedCount++
      if (hit.contextWindow && hit.contextWindow > 0) {
        item.contextWindow = hit.contextWindow
      }
      if (hit.maxTokens && hit.maxTokens > 0) {
        item.maxTokens = hit.maxTokens
      }
      if (hit.supportsReasoning === true) {
        item.supportsReasoning = true
      }
    }
    if (showToast) {
      if (matchedCount > 0) {
        toastSuccess(`已从本地模型库自动补全 ${matchedCount} 个模型的上下文与输出上限`)
      } else {
        toastError('本地模型库暂未匹配到这些模型（可先点击右上角「模型库」后台同步）')
      }
    }
  } catch (error: unknown) {
    console.warn('查询本地模型元数据库缓存失败：', error)
    if (showToast) {
      toastError(error instanceof ApiError ? error.message : '匹配模型库参数失败')
    }
  } finally {
    enrichingSpecs.value = false
  }
}

/**
 * 将 Token 数量格式化为紧凑可读规格（如 128K、1M、4K）。
 *
 * @param tokens Token 数量
 * @returns 紧凑格式文本
 */
function formatTokenCount(tokens?: number | null): string {
  if (!tokens || tokens <= 0) return ''
  if (tokens >= 1_000_000) {
    const m = tokens / 1_000_000
    return `${Number.isInteger(m) ? m : m.toFixed(1)}M`
  }
  if (tokens >= 1_000) {
    const k = Math.round(tokens / 1_000)
    return `${k}K`
  }
  return String(tokens)
}

/**
 * 切换某模型在本渠道内的同用途默认主模型标记（同用途内互斥）。
 *
 * @param target 目标模型条目
 */
function toggleItemDefault(target: EditableChannelModel): void {
  if (!target.enabled) {
    target.enabled = true
  }
  const next = !target.isDefault
  for (const item of selectedModels.value) {
    if (item.modelType === target.modelType) {
      item.isDefault = item.localKey === target.localKey ? next : false
    }
  }
}

/**
 * 切换单条模型的用途类型时同步重置互斥属性。
 *
 * @param target   目标模型条目
 * @param nextType 新的用途类型
 */
function handleItemTypeChange(target: EditableChannelModel, nextType: AiModelType): void {
  target.modelType = nextType
  target.isDefault = false
  if (nextType !== 'CHAT') {
    target.supportsReasoning = false
    target.contextWindow = null
  } else {
    target.maxTokens = target.maxTokens ?? 4096
    target.temperature = target.temperature ?? 0.3
  }
  if (nextType !== 'EMBEDDING') {
    target.embeddingDimensions = null
  }
}

/**
 * 从已选列表中移除指定模型条目。
 *
 * @param localKey 模型行本地渲染键
 */
function removeSelectedModel(localKey: string): void {
  selectedModels.value = selectedModels.value.filter((item) => item.localKey !== localKey)
  delete expandedAdvancedKeys[localKey]
}

/**
 * 清空当前已选的全部模型。
 */
function clearAllSelectedModels(): void {
  selectedModels.value = []
}

/**
 * 调用后端拉取上游 `/models`（或 Ollama `/api/tags`）可用模型列表。
 */
async function handleFetchRemoteModels(): Promise<void> {
  const baseUrl = formState.baseUrl.trim()
  if (!baseUrl || !/^https?:\/\//i.test(baseUrl)) {
    toastError('请先填写有效的接口 Base URL（以 http:// 或 https:// 开头）')
    return
  }

  fetchingModels.value = true
  remoteError.value = ''
  try {
    const sourceModelId =
      !formState.apiKey.trim() && !formState.clearApiKey
        ? props.channel?.models[0]?.id ?? null
        : null
    const res = await fetchRemoteAiModels({
      provider: formState.provider || 'custom',
      baseUrl,
      apiKey: formState.clearApiKey ? '' : formState.apiKey.trim() || undefined,
      sourceModelId,
    })
    remoteResult.value = res
    remotePanelExpanded.value = true
    if (res.models.length === 0) {
      toastError('上游接口已连通，但返回的可用模型列表为空，可手动输入模型 ID')
    } else {
      toastSuccess(`拉取成功：共发现 ${res.models.length} 个模型（${res.latencyMs} ms）`)
    }
  } catch (error: unknown) {
    const message = error instanceof ApiError ? error.message : '拉取上游模型列表失败'
    remoteError.value = message
    toastError(message)
  } finally {
    fetchingModels.value = false
  }
}

/**
 * 校验并原子提交渠道及所有已选模型配置。
 */
async function handleSubmit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (selectedModels.value.length === 0) {
    toastError('请先点击「拉取模型」勾选或手动输入至少一个模型')
    return
  }

  // 前端预校验同渠道内（用途 + 模型名）唯一性
  const seen = new Set<string>()
  for (const item of selectedModels.value) {
    const key = `${item.modelType}|${item.modelName.trim()}`
    if (seen.has(key)) {
      toastError(`模型列表存在重复项：${item.modelName}（${item.modelType}）`)
      return
    }
    seen.add(key)
  }

  submitting.value = true
  try {
    const saved = await saveAiChannel({
      originalChannelKey: props.channel?.channelKey ?? null,
      originalModelIds: props.channel?.models.map((m) => m.id) ?? [],
      name: formState.name.trim(),
      provider: formState.provider || 'custom',
      baseUrl: formState.baseUrl.trim(),
      apiKey: formState.clearApiKey ? '' : formState.apiKey.trim() || undefined,
      clearApiKey: formState.clearApiKey,
      enabled: formState.enabled,
      remark: formState.remark.trim(),
      models: selectedModels.value.map((item) => ({
        id: item.id ?? null,
        name: item.name.trim() || item.modelName.trim(),
        modelName: item.modelName.trim(),
        modelType: item.modelType,
        enabled: item.enabled,
        isDefault: item.isDefault,
        supportsReasoning: item.modelType === 'CHAT' ? item.supportsReasoning : false,
        contextWindow: item.modelType === 'CHAT' ? item.contextWindow : null,
        maxTokens: item.modelType === 'CHAT' ? item.maxTokens : null,
        temperature: item.modelType === 'CHAT' ? item.temperature : null,
        embeddingDimensions: item.modelType === 'EMBEDDING' ? item.embeddingDimensions : null,
        remark: item.remark.trim(),
      })),
    })
    toastSuccess(isEditing.value ? `渠道「${saved.name}」已更新` : `渠道「${saved.name}」已创建`)
    emit('saved', saved)
    emit('update:show', false)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存渠道配置失败')
  } finally {
    submitting.value = false
  }
}

/**
 * 获取模型用途简短中文徽标文案。
 *
 * @param type 模型用途
 * @returns 简短标签文本
 */
function shortTypeLabel(type: AiModelType): string {
  if (type === 'EMBEDDING') return '向量'
  if (type === 'RERANK') return '重排'
  return '对话'
}

watch(
  () => [props.show, props.channel, props.autoFetch] as const,
  ([visible, , shouldAutoFetch]) => {
    if (!visible) return
    initDrawerState()
    if (shouldAutoFetch && formState.baseUrl.trim()) {
      void handleFetchRemoteModels()
    }
  },
)
</script>

<template>
  <NDrawer
    :show="show"
    width="min(780px, 96vw)"
    placement="right"
    :mask-closable="false"
    @update:show="(val: boolean) => emit('update:show', val)"
  >
    <NDrawerContent :native-scrollbar="false" closable>
      <template #header>
        <div class="flex items-center gap-2.5">
          <span class="text-[15.5px] font-semibold text-ink-primary">
            {{ isEditing ? `编辑渠道 · ${channel?.name}` : '新增 AI 渠道' }}
          </span>
          <span
            v-if="isEditing"
            class="rounded-full border border-line bg-subtle px-2 py-0.5 font-mono text-[11px] font-normal text-ink-muted"
          >
            {{ channel?.modelCount ?? 0 }} 个模型
          </span>
        </div>
      </template>

      <div class="space-y-6 pb-2">
        <!-- 第一段：供应商预设与渠道连接配置 -->
        <section class="space-y-3">
          <div class="flex items-center justify-between">
            <h4 class="text-[13px] font-semibold text-ink-primary">1. 渠道连接配置</h4>
            <label class="inline-flex items-center gap-2 text-[12px] text-ink-secondary">
              <span>启用渠道</span>
              <NSwitch v-model:value="formState.enabled" size="small" />
            </label>
          </div>

          <!-- 供应商快捷预设条 -->
          <div class="flex flex-wrap gap-1.5">
            <button
              v-for="preset in AI_PROVIDER_PRESETS"
              :key="preset.key"
              type="button"
              class="ch-preset-chip"
              :class="{ 'is-active': formState.provider === preset.key }"
              @click="applyProviderPreset(preset)"
            >
              {{ preset.label }}
            </button>
          </div>

          <NForm
            ref="formRef"
            :model="formState"
            :rules="formRules"
            label-placement="top"
            size="small"
            :show-require-mark="false"
          >
            <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
              <NFormItem path="name" label="渠道名称">
                <NInput
                  v-model:value="formState.name"
                  placeholder="例如：New-API 中转 / 本地 llama.cpp / DeepSeek"
                  maxlength="64"
                />
              </NFormItem>
              <NFormItem path="provider" label="渠道类型 / 协议">
                <NSelect v-model:value="formState.provider" :options="providerSelectOptions" />
              </NFormItem>
            </div>

            <NFormItem path="baseUrl" label="代理 / 接口地址（Base URL）">
              <NInput
                v-model:value="formState.baseUrl"
                placeholder="例如：https://api.eastfond.com/v1 或 http://127.0.0.1:8080/v1"
              />
            </NFormItem>

            <NFormItem path="apiKey">
              <template #label>
                <div class="flex w-full items-center justify-between gap-2">
                  <span>
                    密钥（API Key）
                    <span class="font-normal text-ink-muted">
                      {{
                        isEditing
                          ? channel?.hasApiKey
                            ? `· 当前：${channel.apiKeyMasked || '已配置'}（留空保持不变）`
                            : '· 当前未配置密钥'
                          : '· 本地接口可留空'
                      }}
                    </span>
                  </span>
                  <NCheckbox
                    v-if="isEditing && channel?.hasApiKey"
                    v-model:checked="formState.clearApiKey"
                    size="small"
                  >
                    清空密钥
                  </NCheckbox>
                </div>
              </template>
              <NInput
                v-model:value="formState.apiKey"
                type="password"
                show-password-on="click"
                :disabled="formState.clearApiKey"
                :placeholder="
                  formState.clearApiKey
                    ? '保存后将清空现有密钥'
                    : isEditing
                      ? '留空保持原有密钥不变（拉取模型也会自动复用原密钥）'
                      : 'sk-...'
                "
              />
            </NFormItem>

            <NFormItem path="remark" label="备注（可选）" :show-feedback="false">
              <NInput
                v-model:value="formState.remark"
                placeholder="渠道用途、计费说明或维护备注"
                maxlength="200"
              />
            </NFormItem>
          </NForm>
        </section>

        <!-- 第二段：拉取模型 & 手动添加 -->
        <section class="space-y-3 border-t border-line-subtle pt-5">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h4 class="text-[13px] font-semibold text-ink-primary">2. 拉取与选择模型</h4>
              <p class="mt-0.5 text-[11.5px] text-ink-muted">
                一键调用上游 <code class="font-mono">/models</code> 拉取全部可用模型，自动识别对话 / 向量 / 重排与推理模型。
              </p>
            </div>
            <div class="flex items-center gap-2">
              <NButton
                v-if="formState.provider !== 'custom'"
                size="small"
                secondary
                @click="fillPresetRecommendedModels"
              >
                <template #icon><Sparkles :size="13" /></template>
                填入预设模型
              </NButton>
              <NButton
                size="small"
                type="primary"
                :loading="fetchingModels"
                @click="handleFetchRemoteModels"
              >
                <template #icon><CloudDownload :size="14" /></template>
                {{ remoteResult ? '重新拉取模型' : '拉取模型' }}
              </NButton>
            </div>
          </div>

          <!-- 手动添加自定义模型输入框 -->
          <div class="flex items-center gap-2">
            <NInput
              v-model:value="manualModelInput"
              size="small"
              placeholder="手动输入自定义模型 ID（支持逗号分隔批量添加，回车确认）"
              @keyup.enter="handleManualAddModels"
            />
            <NButton size="small" secondary @click="handleManualAddModels">
              <template #icon><Plus :size="13.5" /></template>
              添加
            </NButton>
          </div>

          <!-- 拉取错误提示 -->
          <div
            v-if="remoteError"
            class="rounded-lg border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-3 py-2 text-[12px] text-[var(--zg-callout-danger-title)]"
          >
            {{ remoteError }}
          </div>

          <!-- 拉取到的上游模型挑选面板 -->
          <div
            v-if="remoteResult"
            class="overflow-hidden rounded-xl border border-line bg-subtle/60"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line-subtle bg-elevated/70 px-3 py-2">
              <div class="flex flex-wrap items-center gap-2 text-[12px]">
                <span class="font-medium text-ink-primary">
                  已拉取 <strong class="font-mono text-accent-text">{{ remoteResult.models.length }}</strong> 个上游模型
                </span>
                <span class="rounded bg-muted px-1.5 py-0.5 font-mono text-[10.5px] text-ink-muted">
                  {{ remoteResult.latencyMs }} ms
                </span>
                <span class="hidden max-w-[260px] truncate font-mono text-[10.5px] text-ink-faint sm:inline" :title="remoteResult.endpoint">
                  {{ remoteResult.endpoint }}
                </span>
              </div>
              <button
                type="button"
                class="inline-flex items-center gap-1 text-[11.5px] text-ink-muted hover:text-ink-primary"
                @click="remotePanelExpanded = !remotePanelExpanded"
              >
                <span>{{ remotePanelExpanded ? '收起列表' : '展开选择' }}</span>
                <ChevronUp v-if="remotePanelExpanded" :size="13" />
                <ChevronDown v-else :size="13" />
              </button>
            </div>

            <div v-show="remotePanelExpanded" class="space-y-2.5 p-3">
              <!-- 搜索 + 用途过滤 + 批量全选 -->
              <div class="flex flex-wrap items-center gap-2">
                <NInput
                  v-model:value="remoteKeyword"
                  size="small"
                  clearable
                  placeholder="搜索模型 ID 或归属方..."
                  class="min-w-[180px] flex-1"
                >
                  <template #prefix><Search :size="13" class="text-ink-faint" /></template>
                </NInput>

                <div class="flex items-center gap-1">
                  <button
                    v-for="tab in ([
                      { key: 'ALL', label: `全部 ${remoteTypeCounts.ALL}` },
                      { key: 'CHAT', label: `对话 ${remoteTypeCounts.CHAT}` },
                      { key: 'EMBEDDING', label: `向量 ${remoteTypeCounts.EMBEDDING}` },
                      { key: 'RERANK', label: `重排 ${remoteTypeCounts.RERANK}` },
                    ] as const)"
                    :key="tab.key"
                    type="button"
                    class="ch-filter-pill"
                    :class="{ 'is-active': remoteTypeFilter === tab.key }"
                    @click="remoteTypeFilter = tab.key"
                  >
                    {{ tab.label }}
                  </button>
                </div>

                <div class="flex items-center gap-1">
                  <NButton size="tiny" secondary @click="selectAllFilteredRemote">
                    全选({{ filteredRemoteModels.length }})
                  </NButton>
                  <NButton size="tiny" quaternary @click="unselectAllFilteredRemote">
                    取消
                  </NButton>
                </div>
              </div>

              <!-- 可滚动模型标签池 -->
              <div
                v-if="filteredRemoteModels.length > 0"
                class="max-h-[224px] overflow-y-auto pr-1"
              >
                <div class="flex flex-wrap gap-1.5">
                  <button
                    v-for="item in filteredRemoteModels"
                    :key="item.id"
                    type="button"
                    class="ch-remote-chip"
                    :class="{ 'is-selected': selectedModelNameSet.has(item.id) }"
                    :title="
                      [
                        item.id,
                        item.ownedBy ? `归属：${item.ownedBy}` : '',
                        item.contextWindow ? `上下文：${formatTokenCount(item.contextWindow)}` : '',
                        item.maxTokens ? `最大输出：${formatTokenCount(item.maxTokens)}` : '',
                      ]
                        .filter(Boolean)
                        .join(' · ')
                    "
                    @click="toggleRemoteModelSelection(item)"
                  >
                    <span class="ch-remote-check">
                      <Check v-if="selectedModelNameSet.has(item.id)" :size="11" />
                    </span>
                    <span class="max-w-[240px] truncate font-mono text-[11.5px]">
                      {{ item.id }}
                    </span>
                    <span class="ch-type-dot" :class="`is-${item.suggestedType.toLowerCase()}`">
                      {{ shortTypeLabel(item.suggestedType) }}
                    </span>
                    <span
                      v-if="item.contextWindow"
                      class="shrink-0 font-mono text-[10px] text-ink-muted"
                    >
                      {{ formatTokenCount(item.contextWindow) }}
                    </span>
                    <Brain
                      v-if="item.suggestedReasoning"
                      :size="11"
                      class="shrink-0 text-[var(--zg-hue-1-text)]"
                    />
                  </button>
                </div>
              </div>
              <div v-else class="py-4 text-center text-[12px] text-ink-muted">
                没有匹配当前搜索条件的模型。
              </div>
            </div>
          </div>
        </section>

        <!-- 第三段：已选模型配置明细 -->
        <section class="space-y-3 border-t border-line-subtle pt-5">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex flex-wrap items-center gap-2">
              <h4 class="text-[13px] font-semibold text-ink-primary">
                3. 已挂载模型（{{ selectedSummary.total }}）
              </h4>
              <span v-if="selectedSummary.chat" class="ch-stat-tag is-chat">
                对话 {{ selectedSummary.chat }}
              </span>
              <span v-if="selectedSummary.embedding" class="ch-stat-tag is-embedding">
                向量 {{ selectedSummary.embedding }}
              </span>
              <span v-if="selectedSummary.rerank" class="ch-stat-tag is-rerank">
                重排 {{ selectedSummary.rerank }}
              </span>
            </div>

            <div class="flex items-center gap-2">
              <NButton
                v-if="selectedSummary.chat > 0"
                size="tiny"
                secondary
                :loading="enrichingSpecs"
                @click="enrichSelectedModelsFromCatalog(undefined, true)"
              >
                <template #icon><Sparkles :size="12" /></template>
                补全参数
              </NButton>
              <NInput
                v-if="selectedModels.length > 5"
                v-model:value="selectedSearch"
                size="tiny"
                clearable
                placeholder="筛选已选模型..."
                style="width: 150px"
              />
              <NPopconfirm
                v-if="selectedModels.length > 0"
                positive-text="清空"
                negative-text="取消"
                @positive-click="clearAllSelectedModels"
              >
                <template #trigger>
                  <NButton size="tiny" quaternary type="error">清空已选</NButton>
                </template>
                确定清空当前渠道下所有已选模型吗？
              </NPopconfirm>
            </div>
          </div>

          <div
            v-if="selectedModels.length === 0"
            class="rounded-xl border border-dashed border-line bg-subtle/40 px-4 py-8 text-center text-[12.5px] text-ink-muted"
          >
            尚未添加任何模型。请点击上方 <strong class="text-ink-primary">「拉取模型」</strong> 从接口自动获取，或在输入框手动添加模型 ID。
          </div>

          <div v-else class="space-y-2">
            <div
              v-for="item in filteredSelectedModels"
              :key="item.localKey"
              class="ch-selected-row"
              :class="{ 'is-disabled': !item.enabled }"
            >
              <div class="flex flex-wrap items-center gap-2">
                <!-- 模型 ID 与展示别名 -->
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-1.5">
                    <span class="truncate font-mono text-[12.5px] font-medium text-ink-primary" :title="item.modelName">
                      {{ item.modelName }}
                    </span>
                    <span
                      v-if="item.name && item.name !== item.modelName"
                      class="truncate text-[11px] text-ink-muted"
                    >
                      ({{ item.name }})
                    </span>
                    <span
                      v-if="item.modelType === 'CHAT' && (item.contextWindow || item.maxTokens)"
                      class="hidden shrink-0 rounded bg-subtle px-1.5 py-0.5 font-mono text-[10px] text-ink-muted sm:inline-block"
                      title="上下文窗口 / 最大输出 Token"
                    >
                      {{ item.contextWindow ? `${formatTokenCount(item.contextWindow)} ctx` : ''
                      }}{{ item.contextWindow && item.maxTokens ? ' · ' : ''
                      }}{{ item.maxTokens ? `${formatTokenCount(item.maxTokens)} out` : '' }}
                    </span>
                  </div>
                </div>

                <!-- 用途下拉 -->
                <NSelect
                  :value="item.modelType"
                  :options="modelTypeOptions"
                  size="tiny"
                  style="width: 132px"
                  @update:value="(val: AiModelType) => handleItemTypeChange(item, val)"
                />

                <!-- Chat 推理开关芯片 -->
                <NTooltip v-if="item.modelType === 'CHAT'" trigger="hover">
                  <template #trigger>
                    <button
                      type="button"
                      class="ch-icon-toggle"
                      :class="{ 'is-active': item.supportsReasoning }"
                      @click="item.supportsReasoning = !item.supportsReasoning"
                    >
                      <Brain :size="12.5" />
                      <span>推理</span>
                    </button>
                  </template>
                  是否为支持思考过程折叠的推理模型（如 DeepSeek-R1 / QwQ / o3）
                </NTooltip>

                <!-- Embedding 维度快捷输入 -->
                <NInputNumber
                  v-else-if="item.modelType === 'EMBEDDING'"
                  v-model:value="item.embeddingDimensions"
                  size="tiny"
                  :min="64"
                  :max="8192"
                  :show-button="false"
                  placeholder="维度(自动)"
                  style="width: 86px"
                />

                <!-- 设为默认主模型 -->
                <NTooltip trigger="hover">
                  <template #trigger>
                    <button
                      type="button"
                      class="ch-star-btn"
                      :class="{ 'is-active': item.isDefault }"
                      @click="toggleItemDefault(item)"
                    >
                      <Star :size="13" :fill="item.isDefault ? 'currentColor' : 'none'" />
                    </button>
                  </template>
                  {{ item.isDefault ? '已设为同用途默认主模型（点击取消）' : '设为同用途默认主模型' }}
                </NTooltip>

                <!-- 高级参数展开 -->
                <NTooltip trigger="hover">
                  <template #trigger>
                    <button
                      type="button"
                      class="ch-action-icon"
                      :class="{ 'is-open': expandedAdvancedKeys[item.localKey] }"
                      @click="expandedAdvancedKeys[item.localKey] = !expandedAdvancedKeys[item.localKey]"
                    >
                      <Settings2 :size="13" />
                    </button>
                  </template>
                  展示别名与高级参数（Max Tokens / 温度 / 备注）
                </NTooltip>

                <!-- 单个模型启用开关 -->
                <NSwitch v-model:value="item.enabled" size="small" />

                <!-- 移除按钮 -->
                <button
                  type="button"
                  class="ch-action-icon is-danger"
                  title="移除模型"
                  @click="removeSelectedModel(item.localKey)"
                >
                  <X :size="13.5" />
                </button>
              </div>

              <!-- 可折叠高级参数区 -->
              <div
                v-if="expandedAdvancedKeys[item.localKey]"
                class="mt-2.5 grid grid-cols-1 gap-2.5 border-t border-line-subtle pt-2.5 sm:grid-cols-4"
              >
                <div :class="item.modelType === 'CHAT' ? 'sm:col-span-2' : 'sm:col-span-2'">
                  <div class="mb-1 text-[11px] text-ink-muted">门户展示名称</div>
                  <NInput
                    v-model:value="item.name"
                    size="tiny"
                    placeholder="默认同模型 ID"
                    maxlength="64"
                  />
                </div>
                <template v-if="item.modelType === 'CHAT'">
                  <div>
                    <div class="mb-1 text-[11px] text-ink-muted">上下文窗口 (Context)</div>
                    <NInputNumber
                      v-model:value="item.contextWindow"
                      size="tiny"
                      :min="512"
                      :max="10000000"
                      :step="8192"
                      placeholder="自动匹配"
                      class="w-full"
                    />
                  </div>
                  <div>
                    <div class="mb-1 text-[11px] text-ink-muted">最大输出 Token</div>
                    <NInputNumber
                      v-model:value="item.maxTokens"
                      size="tiny"
                      :min="128"
                      :max="2000000"
                      :step="1024"
                      class="w-full"
                    />
                  </div>
                  <div>
                    <div class="mb-1 text-[11px] text-ink-muted">默认温度</div>
                    <NInputNumber
                      v-model:value="item.temperature"
                      size="tiny"
                      :min="0"
                      :max="2"
                      :step="0.1"
                      class="w-full"
                    />
                  </div>
                </template>
                <div :class="item.modelType === 'CHAT' ? 'sm:col-span-3' : 'sm:col-span-2'">
                  <div class="mb-1 text-[11px] text-ink-muted">模型备注</div>
                  <NInput
                    v-model:value="item.remark"
                    size="tiny"
                    placeholder="可选说明"
                    maxlength="200"
                  />
                </div>
              </div>
            </div>
          </div>
        </section>
      </div>

      <template #footer>
        <div class="flex w-full flex-wrap items-center justify-between gap-3">
          <div class="text-[12px] text-ink-muted">
            已选 <strong class="font-mono text-ink-primary">{{ selectedSummary.total }}</strong> 个模型
            <span v-if="selectedSummary.total > 0">
              （对话 {{ selectedSummary.chat }} · 向量 {{ selectedSummary.embedding }} · 重排 {{ selectedSummary.rerank }}）
            </span>
          </div>
          <div class="flex items-center gap-2">
            <NButton size="small" @click="emit('update:show', false)">取消</NButton>
            <NButton size="small" type="primary" :loading="submitting" @click="handleSubmit">
              {{ isEditing ? '保存渠道配置' : '创建渠道' }}
            </NButton>
          </div>
        </div>
      </template>
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.ch-preset-chip {
  height: 26px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 130ms var(--zg-ease),
    background-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.ch-preset-chip:hover {
  border-color: var(--zg-accent-border);
  color: var(--zg-text-primary);
}

.ch-preset-chip.is-active {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-weight: 600;
}

.ch-filter-pill {
  height: 24px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid transparent;
  background-color: transparent;
  color: var(--zg-text-muted);
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
  transition: all 120ms var(--zg-ease);
}

.ch-filter-pill:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ch-filter-pill.is-active {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ch-remote-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 100%;
  height: 28px;
  padding: 0 8px;
  border-radius: 7px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition:
    border-color 120ms var(--zg-ease),
    background-color 120ms var(--zg-ease),
    color 120ms var(--zg-ease);
}

.ch-remote-chip:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.ch-remote-chip.is-selected {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-text-primary);
}

.ch-remote-check {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 4px;
  border: 1px solid var(--zg-border-strong);
  flex-shrink: 0;
}

.ch-remote-chip.is-selected .ch-remote-check {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

.ch-type-dot {
  flex-shrink: 0;
  padding: 0 5px;
  height: 16px;
  line-height: 16px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 600;
}

.ch-type-dot.is-chat,
.ch-stat-tag.is-chat {
  background-color: var(--zg-hue-0-bg);
  color: var(--zg-hue-0-text);
}

.ch-type-dot.is-embedding,
.ch-stat-tag.is-embedding {
  background-color: var(--zg-hue-2-bg);
  color: var(--zg-hue-2-text);
}

.ch-type-dot.is-rerank,
.ch-stat-tag.is-rerank {
  background-color: var(--zg-hue-3-bg);
  color: var(--zg-hue-3-text);
}

.ch-stat-tag {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
}

.ch-selected-row {
  border-radius: 9px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  padding: 9px 11px;
  transition: border-color 140ms var(--zg-ease), opacity 140ms var(--zg-ease);
}

.ch-selected-row:hover {
  border-color: var(--zg-border-strong);
}

.ch-selected-row.is-disabled {
  opacity: 0.62;
}

.ch-icon-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 22px;
  padding: 0 7px;
  border-radius: 5px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  font-size: 11px;
  cursor: pointer;
  transition: all 120ms var(--zg-ease);
}

.ch-icon-toggle.is-active {
  border-color: var(--zg-hue-1-border);
  background-color: var(--zg-hue-1-bg);
  color: var(--zg-hue-1-text);
  font-weight: 600;
}

.ch-star-btn,
.ch-action-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  border: 1px solid transparent;
  background-color: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  transition: all 120ms var(--zg-ease);
}

.ch-star-btn:hover,
.ch-action-icon:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ch-star-btn.is-active {
  color: var(--zg-hue-3-solid);
  background-color: var(--zg-hue-3-bg);
}

.ch-action-icon.is-open {
  color: var(--zg-accent-text);
  background-color: var(--zg-accent-soft);
}

.ch-action-icon.is-danger:hover {
  color: var(--zg-status-err);
  background-color: var(--zg-status-err-bg);
}
</style>
