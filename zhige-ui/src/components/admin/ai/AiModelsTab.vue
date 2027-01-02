<script setup lang="ts">
/**
 * 管理后台「模型配置（渠道管理）」标签页组件。
 * 参考 New-API 渠道设置体验：
 * 1. 顶部默认路由栏：一键查看并切换全局生效的默认对话 / 向量 / 重排主模型；
 * 2. 主体全宽渠道表格：按渠道聚合管理 Base URL、API Key 与多用途模型，支持快捷测速、拉取模型、批量启停与删除；
 * 3. 行展开模型明细：支持逐模型连通性测试（展示耗时、回复预览与自动探测向量维度）、单模型启停、设为默认与删除；
 * 4. 右侧抽屉编辑器：集成上游 `/models` 拉取模型、搜索筛选勾选与原子保存。
 */
import { computed, h, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NDataTable,
  NInput,
  NPopconfirm,
  NRadioButton,
  NRadioGroup,
  NSelect,
  NSwitch,
  NTooltip,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import {
  Activity,
  Brain,
  CheckCircle2,
  CloudDownload,
  Copy,
  Cpu,
  Database,
  Layers,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Server,
  Star,
  Trash2,
  XCircle,
} from 'lucide-vue-next'
import {
  deleteAiChannel,
  deleteAiModel,
  getAiModelCatalogStatus,
  listAiChannels,
  setDefaultAiModel,
  syncAiModelCatalog,
  testAiModel,
  toggleAiChannel,
  updateAiModel,
} from '@/api/ai'
import { ApiError } from '@/api/http'
import AiChannelEditorDrawer from '@/components/admin/ai/AiChannelEditorDrawer.vue'
import { useAiStore } from '@/stores/ai'
import {
  AI_PROVIDER_PRESETS,
  type AiChannel,
  type AiModelCatalogStatus,
  type AiModelConfig,
  type AiModelTestResult,
  type AiModelType,
} from '@/types/ai'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'

/** 模型用途筛选取值 */
type TypeFilter = 'ALL' | AiModelType

/** 渠道状态筛选取值 */
type StatusFilter = 'ALL' | 'ENABLED' | 'DISABLED'

const aiStore = useAiStore()

const loading = ref(false)
const channels = ref<AiChannel[]>([])
const keyword = ref('')
const typeFilter = ref<TypeFilter>('ALL')
const statusFilter = ref<StatusFilter>('ALL')
const expandedRowKeys = ref<string[]>([])

const busyChannelKey = ref<string | null>(null)
const busyModelId = ref<string | null>(null)
const testingModelId = ref<string | null>(null)
const testingChannelKey = ref<string | null>(null)
const switchingDefaultType = ref<AiModelType | null>(null)

/** 单模型最近一次测速结果缓存（按 modelId 索引） */
const modelTestResults = reactive<Record<string, AiModelTestResult>>({})
/** 渠道最近一次代表测速结果缓存（按 channelKey 索引） */
const channelTestResults = reactive<Record<string, AiModelTestResult & { modelName: string }>>({})

// 渠道新建 / 编辑抽屉状态
const drawerVisible = ref(false)
const editingChannel = ref<AiChannel | null>(null)
const drawerAutoFetch = ref(false)

// Models.dev 模型元数据库本地缓存与隐式后台同步状态
const catalogStatus = ref<AiModelCatalogStatus | null>(null)
let catalogPollTimer: number | null = null

const statusFilterOptions = [
  { label: '全部状态', value: 'ALL' },
  { label: '仅已启用', value: 'ENABLED' },
  { label: '仅已禁用', value: 'DISABLED' },
]

/** 展平后的全站模型列表（含所属渠道名，供默认路由切换器使用） */
const allModelsWithChannel = computed<Array<{ model: AiModelConfig; channelName: string }>>(() => {
  const list: Array<{ model: AiModelConfig; channelName: string }> = []
  for (const ch of channels.value) {
    for (const model of ch.models) {
      list.push({ model, channelName: ch.name })
    }
  }
  return list
})

/** 各用途当前生效的默认主模型 ID */
const activeDefaultIds = computed<Record<AiModelType, string | null>>(() => {
  const findDefault = (type: AiModelType): string | null => {
    const enabledItems = allModelsWithChannel.value.filter(
      (x) => x.model.modelType === type && x.model.enabled,
    )
    const explicit = enabledItems.find((x) => x.model.isDefault)
    return explicit?.model.id ?? enabledItems[0]?.model.id ?? null
  }
  return {
    CHAT: findDefault('CHAT'),
    EMBEDDING: findDefault('EMBEDDING'),
    RERANK: findDefault('RERANK'),
  }
})

/** 各用途默认路由下拉选项 */
const defaultRouteOptions = computed<Record<AiModelType, SelectOption[]>>(() => {
  const build = (type: AiModelType): SelectOption[] =>
    allModelsWithChannel.value
      .filter((x) => x.model.modelType === type && x.model.enabled)
      .map(({ model, channelName }) => {
        const dimText =
          type === 'EMBEDDING' && model.embeddingDimensions ? ` · ${model.embeddingDimensions}维` : ''
        const reasonText = type === 'CHAT' && model.supportsReasoning ? ' · 推理' : ''
        return {
          label: `${model.modelName}${dimText}${reasonText}  (${channelName})`,
          value: model.id,
        }
      })
  return {
    CHAT: build('CHAT'),
    EMBEDDING: build('EMBEDDING'),
    RERANK: build('RERANK'),
  }
})

/** 筛选后的渠道列表 */
const filteredChannels = computed<AiChannel[]>(() => {
  const kw = keyword.value.trim().toLowerCase()
  return channels.value.filter((ch) => {
    if (statusFilter.value === 'ENABLED' && !ch.enabled) return false
    if (statusFilter.value === 'DISABLED' && ch.enabled) return false
    if (typeFilter.value !== 'ALL') {
      const hasType = ch.models.some((m) => m.modelType === typeFilter.value)
      if (!hasType) return false
    }
    if (!kw) return true
    return (
      ch.name.toLowerCase().includes(kw) ||
      ch.baseUrl.toLowerCase().includes(kw) ||
      ch.provider.toLowerCase().includes(kw) ||
      (ch.remark ?? '').toLowerCase().includes(kw) ||
      ch.models.some(
        (m) =>
          m.modelName.toLowerCase().includes(kw) ||
          m.name.toLowerCase().includes(kw),
      )
    )
  })
})

/** 全站模型统计 */
const totalStats = computed(() => {
  let chat = 0
  let embedding = 0
  let rerank = 0
  for (const ch of channels.value) {
    chat += ch.chatCount
    embedding += ch.embeddingCount
    rerank += ch.rerankCount
  }
  return {
    channels: channels.value.length,
    models: chat + embedding + rerank,
    chat,
    embedding,
    rerank,
  }
})

/**
 * 加载渠道聚合列表，并按需刷新门户端 AI 元信息缓存。
 *
 * @param syncMeta 是否同步刷新门户元信息
 */
async function fetchChannels(syncMeta = false): Promise<void> {
  loading.value = true
  try {
    channels.value = await listAiChannels()
    // 清理已经不存在的展开键
    const validKeys = new Set(channels.value.map((ch) => ch.channelKey))
    expandedRowKeys.value = expandedRowKeys.value.filter((k) => validKeys.has(k))
    if (syncMeta) {
      void aiStore.fetchMeta(true)
    }
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载 AI 渠道列表失败')
  } finally {
    loading.value = false
  }
}

/**
 * 打开新建渠道抽屉。
 */
function openCreateChannel(): void {
  editingChannel.value = null
  drawerAutoFetch.value = false
  drawerVisible.value = true
}

/**
 * 打开编辑渠道抽屉。
 *
 * @param channel   目标渠道
 * @param autoFetch 是否在打开后自动触发拉取上游模型
 */
function openEditChannel(channel: AiChannel, autoFetch = false): void {
  editingChannel.value = channel
  drawerAutoFetch.value = autoFetch
  drawerVisible.value = true
}

/**
 * 渠道抽屉保存成功后刷新列表与门户缓存，并自动展开刚保存的渠道便于查验。
 *
 * @param saved 保存后的渠道对象
 */
async function handleChannelSaved(saved: AiChannel): Promise<void> {
  await fetchChannels(true)
  if (!expandedRowKeys.value.includes(saved.channelKey)) {
    expandedRowKeys.value = [...expandedRowKeys.value, saved.channelKey]
  }
}

/**
 * 切换指定渠道行的展开/折叠状态。
 *
 * @param channelKey 渠道稳定标识键
 */
function toggleRowExpand(channelKey: string): void {
  if (expandedRowKeys.value.includes(channelKey)) {
    expandedRowKeys.value = expandedRowKeys.value.filter((k) => k !== channelKey)
  } else {
    expandedRowKeys.value = [...expandedRowKeys.value, channelKey]
  }
}

/**
 * 一键复制接口地址到剪贴板。
 *
 * @param text 待复制文本
 */
async function copyText(text: string): Promise<void> {
  try {
    await navigator.clipboard.writeText(text)
    toastSuccess('已复制接口地址')
  } catch {
    toastError('复制失败，请手动选中复制')
  }
}

/**
 * 顶部默认路由栏直接切换某用途的默认主模型。
 *
 * @param type    模型用途
 * @param modelId 新默认模型 ID
 */
async function handleQuickDefaultSwitch(type: AiModelType, modelId: string | null): Promise<void> {
  if (!modelId || modelId === activeDefaultIds.value[type]) return
  switchingDefaultType.value = type
  try {
    await setDefaultAiModel(modelId)
    toastSuccess('已切换默认主模型')
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '切换默认主模型失败')
  } finally {
    switchingDefaultType.value = null
  }
}

/**
 * 批量切换整条渠道的启用/禁用状态。
 *
 * @param channel 目标渠道
 * @param enabled 新启用状态
 */
async function handleToggleChannel(channel: AiChannel, enabled: boolean): Promise<void> {
  busyChannelKey.value = channel.channelKey
  try {
    await toggleAiChannel({
      modelIds: channel.models.map((m) => m.id),
      enabled,
    })
    toastSuccess(enabled ? `已启用渠道「${channel.name}」` : `已停用渠道「${channel.name}」`)
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '切换渠道状态失败')
  } finally {
    busyChannelKey.value = null
  }
}

/**
 * 删除整条渠道及其挂载的所有模型配置。
 *
 * @param channel 目标渠道
 */
async function handleDeleteChannel(channel: AiChannel): Promise<void> {
  busyChannelKey.value = channel.channelKey
  try {
    await deleteAiChannel({
      channelKey: channel.channelKey,
      modelIds: channel.models.map((m) => m.id),
    })
    delete channelTestResults[channel.channelKey]
    for (const m of channel.models) {
      delete modelTestResults[m.id]
    }
    toastSuccess(`已删除渠道「${channel.name}」`)
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '删除渠道失败')
  } finally {
    busyChannelKey.value = null
  }
}

/**
 * 快速测试指定渠道连通性（优先选取该渠道内的默认/首个已启用模型）。
 *
 * @param channel 目标渠道
 */
async function handleTestChannel(channel: AiChannel): Promise<void> {
  const target =
    channel.models.find((m) => m.enabled && m.isDefault) ??
    channel.models.find((m) => m.enabled) ??
    channel.models[0]
  if (!target) {
    toastError('该渠道暂无可测试模型')
    return
  }

  testingChannelKey.value = channel.channelKey
  try {
    const result = await testAiModel(target.id)
    modelTestResults[target.id] = result
    channelTestResults[channel.channelKey] = {
      ...result,
      modelName: target.modelName,
    }
    if (result.success) {
      toastSuccess(`渠道「${channel.name}」连通正常（${target.modelName} · ${result.latencyMs}ms）`)
      if (result.dimensions) {
        await fetchChannels(false)
      }
    } else {
      toastError(`渠道「${channel.name}」测试失败：${result.message}`)
    }
  } catch (error: unknown) {
    const message = error instanceof ApiError ? error.message : '渠道连通性测试失败'
    const failed = { success: false, latencyMs: 0, message }
    modelTestResults[target.id] = failed
    channelTestResults[channel.channelKey] = { ...failed, modelName: target.modelName }
    toastError(message)
  } finally {
    testingChannelKey.value = null
  }
}

/**
 * 测试渠道内单个模型的连通性。
 *
 * @param channel 所属渠道
 * @param model   目标模型
 */
async function handleTestSingleModel(channel: AiChannel, model: AiModelConfig): Promise<void> {
  testingModelId.value = model.id
  try {
    const result = await testAiModel(model.id)
    modelTestResults[model.id] = result
    channelTestResults[channel.channelKey] = { ...result, modelName: model.modelName }
    if (result.success) {
      toastSuccess(`「${model.modelName}」连通正常（${result.latencyMs}ms）`)
      if (result.dimensions) {
        await fetchChannels(false)
      }
    } else {
      toastError(`「${model.modelName}」测试失败：${result.message}`)
    }
  } catch (error: unknown) {
    const message = error instanceof ApiError ? error.message : '模型连通性测试失败'
    modelTestResults[model.id] = { success: false, latencyMs: 0, message }
    toastError(message)
  } finally {
    testingModelId.value = null
  }
}

/**
 * 切换单个模型的启用/禁用状态。
 *
 * @param model   目标模型
 * @param enabled 新启用状态
 */
async function handleToggleSingleModel(model: AiModelConfig, enabled: boolean): Promise<void> {
  busyModelId.value = model.id
  try {
    await updateAiModel(model.id, {
      name: model.name,
      modelType: model.modelType,
      provider: model.provider,
      baseUrl: model.baseUrl,
      modelName: model.modelName,
      enabled,
      isDefault: enabled ? model.isDefault : false,
      supportsReasoning: model.supportsReasoning,
      maxTokens: model.maxTokens ?? null,
      temperature: model.temperature ?? null,
      embeddingDimensions: model.embeddingDimensions ?? null,
      remark: model.remark ?? '',
    })
    toastSuccess(enabled ? `已启用「${model.modelName}」` : `已停用「${model.modelName}」`)
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '切换模型状态失败')
  } finally {
    busyModelId.value = null
  }
}

/**
 * 将单个模型设为同用途默认主模型。
 *
 * @param model 目标模型
 */
async function handleSetSingleDefault(model: AiModelConfig): Promise<void> {
  if (model.isDefault) return
  busyModelId.value = model.id
  try {
    await setDefaultAiModel(model.id)
    toastSuccess(`已将「${model.modelName}」设为默认主模型`)
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '设置默认模型失败')
  } finally {
    busyModelId.value = null
  }
}

/**
 * 删除渠道内单个模型配置。
 *
 * @param model 目标模型
 */
async function handleDeleteSingleModel(model: AiModelConfig): Promise<void> {
  busyModelId.value = model.id
  try {
    await deleteAiModel(model.id)
    delete modelTestResults[model.id]
    toastSuccess(`已移除模型「${model.modelName}」`)
    await fetchChannels(true)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '移除模型失败')
  } finally {
    busyModelId.value = null
  }
}

/**
 * 获取供应商可读中文标签。
 *
 * @param providerKey 供应商键值
 * @returns 可读展示标签
 */
function getProviderLabel(providerKey: string): string {
  return AI_PROVIDER_PRESETS.find((item) => item.key === providerKey)?.label || providerKey || '自定义'
}

/**
 * 停止模型元数据库后台同步状态轮询。
 */
function stopCatalogPolling(): void {
  if (catalogPollTimer !== null) {
    window.clearTimeout(catalogPollTimer)
    catalogPollTimer = null
  }
}

/**
 * 加载 Models.dev 模型元数据库本地缓存状态，并在后台同步进行中时静默轮询至完成。
 *
 * @param notifyOnComplete 若由用户主动点击触发同步，则在同步结束时给出轻提示
 */
async function fetchCatalogStatus(notifyOnComplete = false): Promise<void> {
  try {
    const status = await getAiModelCatalogStatus()
    const wasSyncing = catalogStatus.value?.syncing ?? false
    catalogStatus.value = status
    stopCatalogPolling()
    if (status.syncing) {
      catalogPollTimer = window.setTimeout(() => {
        catalogPollTimer = null
        void fetchCatalogStatus(notifyOnComplete || wasSyncing)
      }, 3000)
    } else if (notifyOnComplete && wasSyncing) {
      if (status.lastError) {
        toastError(`模型库后台同步未成功：${status.lastError}`)
      } else if (status.ready) {
        toastSuccess(`模型元数据库已同步：收录 ${status.modelCount} 个模型`)
      }
    }
  } catch (error: unknown) {
    console.warn('读取模型元数据库缓存状态失败：', error)
  }
}

/**
 * 隐式触发后台异步同步 Models.dev 模型元数据库（不阻塞当前页面操作）。
 */
async function handleSyncCatalog(): Promise<void> {
  if (catalogStatus.value?.syncing) return
  try {
    const status = await syncAiModelCatalog()
    catalogStatus.value = status
    toastSuccess('已发起模型库后台同步（每日凌晨 03:30 也会自动更新）')
    stopCatalogPolling()
    catalogPollTimer = window.setTimeout(() => {
      catalogPollTimer = null
      void fetchCatalogStatus(true)
    }, 2500)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '触发模型库后台同步失败')
  }
}

/**
 * 将 Token 数格式化为紧凑可读规格（如 128K / 1M）。
 *
 * @param tokens Token 数量
 * @returns 紧凑规格文本
 */
function formatTokenSpec(tokens?: number | null): string {
  if (!tokens || tokens <= 0) return ''
  if (tokens >= 1_000_000) {
    const m = tokens / 1_000_000
    return `${Number.isInteger(m) ? m : m.toFixed(1)}M`
  }
  if (tokens >= 1_000) {
    return `${Math.round(tokens / 1_000)}K`
  }
  return String(tokens)
}

/** 模型库同步按钮悬浮提示文案 */
const catalogTooltipText = computed(() => {
  const s = catalogStatus.value
  if (!s) return 'Models.dev 模型元数据库（本地缓存 + 每日 03:30 自动定时同步）'
  if (s.syncing) return '正在后台静默同步 models.dev 模型元数据，不影响当前页面使用...'
  const lines = [
    s.ready
      ? `本地模型库已缓存 ${s.modelCount} 个模型（覆盖 ${s.providerCount} 个供应商）`
      : '本地模型库尚未就绪，点击可后台同步',
    s.syncedAt ? `上次同步：${formatDateTime(s.syncedAt)}` : '新增模型时自动匹配上下文长度与最大输出',
    '每日 03:30 自动后台更新 · 点击可立即后台刷新',
  ]
  if (s.lastError) {
    lines.push(`上次同步异常：${s.lastError}`)
  }
  return lines.join('\n')
})

/**
 * 获取模型用途简短中文名。
 *
 * @param type 模型用途枚举
 * @returns 中文简称
 */
function shortTypeText(type: AiModelType): string {
  if (type === 'EMBEDDING') return '向量'
  if (type === 'RERANK') return '重排'
  return '对话'
}

/**
 * 渲染渠道展开后的模型明细子列表。
 *
 * @param row 当前展开的渠道行数据
 * @returns VNode 渲染节点
 */
function renderExpandedModels(row: AiChannel) {
  return h('div', { class: 'ch-expand-panel' }, [
    h(
      'div',
      { class: 'mb-2.5 flex flex-wrap items-center justify-between gap-2' },
      [
        h('div', { class: 'flex items-center gap-2 text-[12px] text-ink-secondary' }, [
          h('span', { class: 'font-semibold text-ink-primary' }, `渠道模型明细（${row.models.length}）`),
          h('span', { class: 'text-ink-muted' }, '点击单个模型可独立测速、设为默认或调整启停'),
        ]),
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            type: 'primary',
            onClick: () => openEditChannel(row, true),
          },
          {
            icon: () => h(CloudDownload, { size: 12.5 }),
            default: () => '拉取 / 增删模型',
          },
        ),
      ],
    ),
    h(
      'div',
      { class: 'space-y-1.5' },
      row.models.map((model) => {
        const testRes = modelTestResults[model.id]
        const typeClass = `is-${model.modelType.toLowerCase()}`
        return h(
          'div',
          {
            key: model.id,
            class: ['ch-submodel-row', !model.enabled ? 'is-disabled' : ''],
          },
          [
            h('div', { class: 'flex flex-wrap items-center gap-2 min-w-0 flex-1' }, [
              h('span', { class: ['ch-type-badge', typeClass] }, shortTypeText(model.modelType)),
              h(
                'span',
                {
                  class: 'font-mono text-[12.5px] font-medium text-ink-primary truncate',
                  title: model.modelName,
                },
                model.modelName,
              ),
              model.name && model.name !== model.modelName
                ? h('span', { class: 'text-[11.5px] text-ink-muted truncate' }, `· ${model.name}`)
                : null,
              model.isDefault
                ? h('span', { class: 'ch-mini-badge is-accent' }, [
                    h(Star, { size: 10, fill: 'currentColor' }),
                    '默认',
                  ])
                : null,
              model.supportsReasoning
                ? h('span', { class: 'ch-mini-badge is-info' }, [h(Brain, { size: 10 }), '推理'])
                : null,
              model.modelType === 'CHAT' && (model.contextWindow || model.maxTokens)
                ? h(
                    'span',
                    {
                      class: 'rounded bg-muted px-1.5 py-0.5 font-mono text-[10.5px] text-ink-muted',
                      title: '上下文窗口 / 最大输出 Token',
                    },
                    [
                      model.contextWindow ? `${formatTokenSpec(model.contextWindow)} ctx` : '',
                      model.contextWindow && model.maxTokens ? ' · ' : '',
                      model.maxTokens ? `${formatTokenSpec(model.maxTokens)} out` : '',
                    ].join(''),
                  )
                : null,
              model.embeddingDimensions
                ? h(
                    'span',
                    { class: 'rounded bg-muted px-1.5 py-0.5 font-mono text-[10.5px] text-ink-muted' },
                    `${model.embeddingDimensions} 维`,
                  )
                : null,
            ]),

            // 测速反馈徽章（行内即时呈现）
            testRes
              ? h(
                  'div',
                  {
                    class: [
                      'inline-flex items-center gap-1 rounded-md px-2 py-0.5 text-[11px] font-mono',
                      testRes.success ? 'ch-latency is-ok' : 'ch-latency is-err',
                    ],
                    title: testRes.replyPreview
                      ? `${testRes.message} | 回复：${testRes.replyPreview}`
                      : testRes.message,
                  },
                  [
                    testRes.success ? h(CheckCircle2, { size: 11.5 }) : h(XCircle, { size: 11.5 }),
                    testRes.success
                      ? `${testRes.latencyMs} ms${testRes.dimensions ? ` · ${testRes.dimensions}维` : ''}`
                      : testRes.message.slice(0, 32),
                  ],
                )
              : null,

            // 单模型快捷操作
            h('div', { class: 'flex items-center gap-1.5 shrink-0' }, [
              h(
                NButton,
                {
                  size: 'tiny',
                  secondary: true,
                  loading: testingModelId.value === model.id,
                  onClick: () => void handleTestSingleModel(row, model),
                },
                {
                  icon: () => h(Activity, { size: 11.5 }),
                  default: () => '测速',
                },
              ),
              !model.isDefault
                ? h(
                    NButton,
                    {
                      size: 'tiny',
                      secondary: true,
                      type: 'primary',
                      disabled: !model.enabled,
                      loading: busyModelId.value === model.id,
                      onClick: () => void handleSetSingleDefault(model),
                    },
                    {
                      icon: () => h(Star, { size: 11.5 }),
                      default: () => '设默认',
                    },
                  )
                : null,
              h(NSwitch, {
                size: 'small',
                value: model.enabled,
                loading: busyModelId.value === model.id,
                'onUpdate:value': (val: boolean) => void handleToggleSingleModel(model, val),
              }),
              h(
                NPopconfirm,
                {
                  positiveText: '移除',
                  negativeText: '取消',
                  onPositiveClick: () => void handleDeleteSingleModel(model),
                },
                {
                  trigger: () =>
                    h(
                      NButton,
                      {
                        size: 'tiny',
                        quaternary: true,
                        type: 'error',
                        loading: busyModelId.value === model.id,
                      },
                      { icon: () => h(Trash2, { size: 12 }) },
                    ),
                  default: () => `确定从渠道中移除模型「${model.modelName}」吗？`,
                },
              ),
            ]),
          ],
        )
      }),
    ),
  ])
}

/** New-API 风格渠道表格列定义 */
const columns = computed<DataTableColumns<AiChannel>>(() => [
  {
    type: 'expand',
    width: 38,
    renderExpand: (row) => renderExpandedModels(row),
  },
  {
    title: '渠道名称',
    key: 'name',
    minWidth: 170,
    render: (row) =>
      h('div', { class: 'space-y-1 py-0.5' }, [
        h('div', { class: 'flex items-center gap-1.5' }, [
          h(
            'button',
            {
              type: 'button',
              class: 'text-left text-[13.5px] font-semibold text-ink-primary hover:text-accent-text transition-colors cursor-pointer',
              onClick: () => toggleRowExpand(row.channelKey),
            },
            row.name,
          ),
        ]),
        h('div', { class: 'flex flex-wrap items-center gap-1.5' }, [
          h(
            'span',
            { class: 'rounded border border-line bg-subtle px-1.5 py-0.5 text-[10.5px] font-medium text-ink-secondary' },
            getProviderLabel(row.provider),
          ),
          row.remark
            ? h(
                'span',
                { class: 'max-w-[140px] truncate text-[11px] text-ink-muted', title: row.remark },
                row.remark,
              )
            : null,
        ]),
      ]),
  },
  {
    title: '接口地址 / 密钥',
    key: 'baseUrl',
    minWidth: 230,
    render: (row) =>
      h('div', { class: 'space-y-1 py-0.5' }, [
        h('div', { class: 'flex items-center gap-1.5' }, [
          h(
            'code',
            {
              class: 'max-w-[230px] truncate font-mono text-[11.5px] text-ink-secondary',
              title: row.baseUrl,
            },
            row.baseUrl,
          ),
          h(
            'button',
            {
              type: 'button',
              class: 'inline-flex h-5 w-5 shrink-0 items-center justify-center rounded text-ink-faint hover:bg-hover hover:text-ink-primary cursor-pointer',
              title: '复制 Base URL',
              onClick: () => void copyText(row.baseUrl),
            },
            [h(Copy, { size: 11.5 })],
          ),
        ]),
        h('div', { class: 'font-mono text-[11px] text-ink-faint' }, [
          row.hasApiKey ? `Key: ${row.apiKeyMasked || '已配置'}` : 'Key: 未配置（免鉴权）',
        ]),
      ]),
  },
  {
    title: '已配置模型',
    key: 'models',
    minWidth: 260,
    render: (row) => {
      const visibleModels = row.models.slice(0, 4)
      const hiddenCount = Math.max(0, row.models.length - visibleModels.length)
      return h('div', { class: 'flex flex-wrap items-center gap-1.5 py-0.5' }, [
        ...visibleModels.map((m) =>
          h(
            NTooltip,
            { key: m.id, trigger: 'hover' },
            {
              trigger: () =>
                h(
                  'button',
                  {
                    type: 'button',
                    class: [
                      'ch-model-pill',
                      `is-${m.modelType.toLowerCase()}`,
                      !m.enabled ? 'is-off' : '',
                      m.isDefault ? 'is-default' : '',
                    ],
                    onClick: () => toggleRowExpand(row.channelKey),
                  },
                  [
                    m.isDefault ? h(Star, { size: 10, fill: 'currentColor' }) : null,
                    h('span', { class: 'max-w-[165px] truncate font-mono' }, m.modelName),
                  ],
                ),
              default: () =>
                `${shortTypeText(m.modelType)}模型 · ${m.modelName}${m.isDefault ? '（默认主模型）' : ''}${m.embeddingDimensions ? ` · ${m.embeddingDimensions}维` : ''}`,
            },
          ),
        ),
        hiddenCount > 0
          ? h(
              'button',
              {
                type: 'button',
                class: 'rounded-md border border-line bg-subtle px-1.5 py-0.5 font-mono text-[11px] text-ink-muted hover:border-accent-border hover:text-accent-text cursor-pointer',
                onClick: () => toggleRowExpand(row.channelKey),
              },
              `+${hiddenCount} 展开`,
            )
          : null,
      ])
    },
  },
  {
    title: '状态',
    key: 'enabled',
    width: 82,
    align: 'center',
    render: (row) =>
      h(NSwitch, {
        size: 'small',
        value: row.enabled,
        loading: busyChannelKey.value === row.channelKey,
        'onUpdate:value': (val: boolean) => void handleToggleChannel(row, val),
      }),
  },
  {
    title: '响应测试',
    key: 'latency',
    width: 118,
    render: (row) => {
      const testRes = channelTestResults[row.channelKey]
      const isTesting = testingChannelKey.value === row.channelKey
      if (testRes) {
        const speedClass = !testRes.success
          ? 'is-err'
          : testRes.latencyMs < 1500
            ? 'is-ok'
            : 'is-warn'
        return h(
          NTooltip,
          { trigger: 'hover' },
          {
            trigger: () =>
              h(
                'button',
                {
                  type: 'button',
                  class: ['ch-latency-btn', speedClass],
                  disabled: isTesting,
                  onClick: () => void handleTestChannel(row),
                },
                [
                  h(Activity, { size: 11.5 }),
                  h(
                    'span',
                    { class: 'zg-tabular font-mono' },
                    isTesting ? '测试中...' : testRes.success ? `${testRes.latencyMs} ms` : '失败 · 重试',
                  ),
                ],
              ),
            default: () => `${testRes.modelName}：${testRes.message}（点击重新测速）`,
          },
        )
      }
      return h(
        NButton,
        {
          size: 'tiny',
          secondary: true,
          loading: isTesting,
          onClick: () => void handleTestChannel(row),
        },
        {
          icon: () => h(Activity, { size: 11.5 }),
          default: () => '测试',
        },
      )
    },
  },
  {
    title: '操作',
    key: 'actions',
    width: 196,
    align: 'right',
    render: (row) =>
      h('div', { class: 'flex items-center justify-end gap-1' }, [
        h(
          NButton,
          {
            size: 'tiny',
            secondary: true,
            type: 'primary',
            onClick: () => openEditChannel(row, true),
          },
          {
            icon: () => h(CloudDownload, { size: 12 }),
            default: () => '拉取模型',
          },
        ),
        h(
          NButton,
          {
            size: 'tiny',
            quaternary: true,
            onClick: () => openEditChannel(row, false),
          },
          {
            icon: () => h(Pencil, { size: 12 }),
            default: () => '编辑',
          },
        ),
        h(
          NPopconfirm,
          {
            positiveText: '删除',
            negativeText: '取消',
            onPositiveClick: () => void handleDeleteChannel(row),
          },
          {
            trigger: () =>
              h(
                NButton,
                {
                  size: 'tiny',
                  quaternary: true,
                  type: 'error',
                  loading: busyChannelKey.value === row.channelKey,
                },
                {
                  icon: () => h(Trash2, { size: 12 }),
                },
              ),
            default: () =>
              `确定删除渠道「${row.name}」及其挂载的全部 ${row.modelCount} 个模型吗？`,
          },
        ),
      ]),
  },
])

onMounted(() => {
  void fetchChannels()
  void fetchCatalogStatus()
})

onBeforeUnmount(() => {
  stopCatalogPolling()
})
</script>

<template>
  <div class="space-y-4">
    <!-- 顶部「当前生效默认主模型」三联路由条 -->
    <div class="grid grid-cols-1 gap-2.5 md:grid-cols-3">
      <div class="ch-route-slot">
        <div class="mb-1.5 flex items-center justify-between gap-2">
          <span class="inline-flex items-center gap-1.5 text-[12px] font-semibold text-ink-primary">
            <Cpu :size="13.5" class="text-[var(--zg-hue-0-text)]" />
            默认对话模型 (Chat)
          </span>
          <span class="font-mono text-[11px] text-ink-muted">{{ totalStats.chat }} 个可用</span>
        </div>
        <NSelect
          size="small"
          :value="activeDefaultIds.CHAT"
          :options="defaultRouteOptions.CHAT"
          :loading="switchingDefaultType === 'CHAT'"
          placeholder="未配置可用对话模型"
          @update:value="(val: string | null) => handleQuickDefaultSwitch('CHAT', val)"
        />
      </div>

      <div class="ch-route-slot">
        <div class="mb-1.5 flex items-center justify-between gap-2">
          <span class="inline-flex items-center gap-1.5 text-[12px] font-semibold text-ink-primary">
            <Layers :size="13.5" class="text-[var(--zg-hue-2-text)]" />
            默认向量模型 (Embedding)
          </span>
          <span class="font-mono text-[11px] text-ink-muted">{{ totalStats.embedding }} 个可用</span>
        </div>
        <NSelect
          size="small"
          :value="activeDefaultIds.EMBEDDING"
          :options="defaultRouteOptions.EMBEDDING"
          :loading="switchingDefaultType === 'EMBEDDING'"
          placeholder="未配置可用向量模型"
          @update:value="(val: string | null) => handleQuickDefaultSwitch('EMBEDDING', val)"
        />
      </div>

      <div class="ch-route-slot">
        <div class="mb-1.5 flex items-center justify-between gap-2">
          <span class="inline-flex items-center gap-1.5 text-[12px] font-semibold text-ink-primary">
            <Activity :size="13.5" class="text-[var(--zg-hue-3-text)]" />
            默认重排模型 (Rerank)
          </span>
          <span class="font-mono text-[11px] text-ink-muted">{{ totalStats.rerank }} 个 · 可选</span>
        </div>
        <NSelect
          size="small"
          :value="activeDefaultIds.RERANK"
          :options="defaultRouteOptions.RERANK"
          :loading="switchingDefaultType === 'RERANK'"
          placeholder="未配置（检索自动回退 RRF）"
          @update:value="(val: string | null) => handleQuickDefaultSwitch('RERANK', val)"
        />
      </div>
    </div>

    <!-- New-API 风格筛选与操作工具栏 -->
    <div class="flex flex-wrap items-center justify-between gap-2.5">
      <div class="flex flex-wrap items-center gap-2">
        <NInput
          v-model:value="keyword"
          size="small"
          clearable
          placeholder="搜索渠道名 / Base URL / 模型 ID..."
          style="width: 240px"
        >
          <template #prefix><Search :size="13.5" class="text-ink-faint" /></template>
        </NInput>

        <NRadioGroup v-model:value="typeFilter" size="small">
          <NRadioButton value="ALL">全部 ({{ totalStats.channels }})</NRadioButton>
          <NRadioButton value="CHAT">对话</NRadioButton>
          <NRadioButton value="EMBEDDING">向量</NRadioButton>
          <NRadioButton value="RERANK">重排</NRadioButton>
        </NRadioGroup>

        <NSelect
          v-model:value="statusFilter"
          size="small"
          :options="statusFilterOptions"
          style="width: 112px"
        />
      </div>

      <div class="flex items-center gap-2">
        <NTooltip trigger="hover">
          <template #trigger>
            <NButton
              size="small"
              quaternary
              :loading="catalogStatus?.syncing"
              @click="handleSyncCatalog"
            >
              <template #icon><Database :size="13.5" /></template>
              <span class="hidden sm:inline">
                {{
                  catalogStatus?.syncing
                    ? '同步模型库...'
                    : catalogStatus?.ready
                      ? `模型库 (${catalogStatus.modelCount})`
                      : '同步模型库'
                }}
              </span>
            </NButton>
          </template>
          <span class="whitespace-pre-line text-[12px]">{{ catalogTooltipText }}</span>
        </NTooltip>
        <NButton size="small" secondary :loading="loading" @click="fetchChannels(true)">
          <template #icon><RefreshCw :size="13.5" /></template>
          刷新
        </NButton>
        <NButton size="small" type="primary" @click="openCreateChannel">
          <template #icon><Plus :size="14" /></template>
          添加渠道
        </NButton>
      </div>
    </div>

    <!-- 主体全宽渠道管理表 -->
    <div
      v-if="!loading && channels.length === 0"
      class="rounded-card border border-dashed border-line bg-elevated px-6 py-14 text-center"
    >
      <Server :size="26" class="mx-auto text-ink-faint" />
      <h3 class="mt-3 text-[15px] font-semibold text-ink-primary">还没有配置任何 AI 渠道</h3>
      <p class="mt-1 text-[13px] text-ink-muted">
        添加一个 OpenAI 兼容渠道（如 New-API、DeepSeek、硅基流动、Ollama），即可一键拉取全部对话 / 向量 / 重排模型。
      </p>
      <NButton type="primary" size="small" class="mt-4" @click="openCreateChannel">
        <template #icon><Plus :size="14" /></template>
        添加第一个渠道
      </NButton>
    </div>

    <div v-else class="overflow-hidden rounded-xl border border-line bg-elevated shadow-sm">
      <NDataTable
        v-model:expanded-row-keys="expandedRowKeys"
        :columns="columns"
        :data="filteredChannels"
        :loading="loading"
        :row-key="(row: AiChannel) => row.channelKey"
        :bordered="false"
        size="small"
        :scroll-x="1040"
      />
    </div>

    <!-- 渠道新建 / 编辑 & 拉取模型抽屉 -->
    <AiChannelEditorDrawer
      v-model:show="drawerVisible"
      :channel="editingChannel"
      :auto-fetch="drawerAutoFetch"
      @saved="handleChannelSaved"
    />
  </div>
</template>

<style scoped>
.ch-route-slot {
  border-radius: 10px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  padding: 11px 13px;
  transition: border-color 140ms var(--zg-ease);
}

.ch-route-slot:hover {
  border-color: var(--zg-border-strong);
}

:deep(.ch-expand-panel) {
  border-radius: 8px;
  background-color: var(--zg-bg-subtle);
  padding: 12px 14px;
}

:deep(.ch-submodel-row) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-elevated);
  padding: 7px 11px;
  transition: border-color 120ms var(--zg-ease), opacity 120ms var(--zg-ease);
}

:deep(.ch-submodel-row:hover) {
  border-color: var(--zg-border-default);
}

:deep(.ch-submodel-row.is-disabled) {
  opacity: 0.62;
}

:deep(.ch-type-badge) {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 7px;
  border-radius: 5px;
  font-size: 10.5px;
  font-weight: 600;
  flex-shrink: 0;
}

:deep(.ch-type-badge.is-chat) {
  background-color: var(--zg-hue-0-bg);
  color: var(--zg-hue-0-text);
}

:deep(.ch-type-badge.is-embedding) {
  background-color: var(--zg-hue-2-bg);
  color: var(--zg-hue-2-text);
}

:deep(.ch-type-badge.is-rerank) {
  background-color: var(--zg-hue-3-bg);
  color: var(--zg-hue-3-text);
}

:deep(.ch-model-pill) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 23px;
  padding: 0 7px;
  border-radius: 6px;
  border: 1px solid transparent;
  font-size: 11px;
  cursor: pointer;
  transition: filter 120ms var(--zg-ease), opacity 120ms var(--zg-ease);
}

:deep(.ch-model-pill:hover) {
  filter: brightness(1.06);
}

:deep(.ch-model-pill.is-chat) {
  border-color: var(--zg-hue-0-border);
  background-color: var(--zg-hue-0-bg);
  color: var(--zg-hue-0-text);
}

:deep(.ch-model-pill.is-embedding) {
  border-color: var(--zg-hue-2-border);
  background-color: var(--zg-hue-2-bg);
  color: var(--zg-hue-2-text);
}

:deep(.ch-model-pill.is-rerank) {
  border-color: var(--zg-hue-3-border);
  background-color: var(--zg-hue-3-bg);
  color: var(--zg-hue-3-text);
}

:deep(.ch-model-pill.is-off) {
  opacity: 0.45;
  text-decoration: line-through;
}

:deep(.ch-mini-badge) {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 19px;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 600;
}

:deep(.ch-mini-badge.is-accent) {
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

:deep(.ch-mini-badge.is-info) {
  border: 1px solid var(--zg-hue-1-border);
  background-color: var(--zg-hue-1-bg);
  color: var(--zg-hue-1-text);
}

:deep(.ch-latency-btn) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid transparent;
  font-size: 11px;
  font-weight: 600;
  cursor: pointer;
}

:deep(.ch-latency.is-ok),
:deep(.ch-latency-btn.is-ok) {
  border-color: var(--zg-callout-tip-border);
  background-color: var(--zg-callout-tip-bg);
  color: var(--zg-status-ok);
}

:deep(.ch-latency-btn.is-warn) {
  border-color: var(--zg-hue-3-border);
  background-color: var(--zg-status-warn-bg);
  color: var(--zg-status-warn);
}

:deep(.ch-latency.is-err),
:deep(.ch-latency-btn.is-err) {
  border-color: var(--zg-callout-danger-border);
  background-color: var(--zg-status-err-bg);
  color: var(--zg-status-err);
}
</style>
