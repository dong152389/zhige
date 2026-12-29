<script setup lang="ts">
/**
 * 文件存储配置管理卡片组件。
 * 支持在设置页动态维护 DB / LOCAL / FTP / SFTP / S3 五种文件存储配置，
 * 提供新增、编辑、删除、切换主配置与一键连通性测试能力，保存后立即热生效。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NPopconfirm,
  NSelect,
  NSpin,
  NSwitch,
  type FormInst,
  type FormRules,
} from 'naive-ui'
import {
  CheckCircle2,
  Cloud,
  Database,
  ExternalLink,
  FolderOpen,
  HardDrive,
  Image,
  Pencil,
  Play,
  Plus,
  Server,
  Star,
  Trash2,
} from 'lucide-vue-next'
import {
  createFileConfig,
  deleteFileConfig,
  listFileConfigs,
  setMasterFileConfig,
  testFileConfig,
  updateFileConfig,
} from '@/api/fileConfig'
import { ApiError } from '@/api/http'
import {
  FILE_STORAGE_OPTIONS,
  FILE_STORAGE_TYPE,
  type FileClientConfigMap,
  type FileConfigItem,
  type FileStorageType,
  type FtpConnectionMode,
} from '@/types/fileConfig'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'

/** 表单绑定的统一编辑模型 */
interface StorageFormState {
  name: string
  storage: FileStorageType
  remark: string
  // 公共可选自定义域名
  domain: string
  // LOCAL / FTP / SFTP 基础路径
  basePath: string
  // FTP / SFTP 连接参数
  host: string
  port: number
  username: string
  password: string
  mode: FtpConnectionMode
  // S3 参数
  endpoint: string
  bucket: string
  accessKey: string
  accessSecret: string
  enablePathStyleAccess: boolean
  enablePublicAccess: boolean
  region: string
  // 自定义 Web 图床参数（对齐 PicGo web-uploader）
  paramName: string
  jsonPath: string
  customHeader: string
}

const loading = ref(false)
const configs = ref<FileConfigItem[]>([])
const actionBusyId = ref<string | null>(null)
const testingId = ref<string | null>(null)
const lastTestResult = ref<{ name: string; url: string } | null>(null)

// ---------- 新增 / 编辑弹窗状态 ----------
const modalVisible = ref(false)
const editingId = ref<string | null>(null)
const submitting = ref(false)
const formRef = ref<FormInst | null>(null)

const formState = reactive<StorageFormState>(createDefaultFormState(FILE_STORAGE_TYPE.LOCAL))

const storageSelectOptions = FILE_STORAGE_OPTIONS.map((item) => ({
  label: `${item.label} (${item.code})`,
  value: item.value,
}))

const ftpModeOptions: Array<{ label: string; value: FtpConnectionMode }> = [
  { label: '被动模式（Passive，推荐）', value: 'Passive' },
  { label: '主动模式（Active）', value: 'Active' },
]

const currentStorageOption = computed(() =>
  FILE_STORAGE_OPTIONS.find((item) => item.value === formState.storage),
)

const isEditing = computed(() => editingId.value !== null)

/**
 * 构建指定存储器类型的默认表单初始值。
 *
 * @param storage 目标存储器类型编码
 * @returns 初始化完成的表单状态对象
 */
function createDefaultFormState(storage: FileStorageType): StorageFormState {
  return {
    name: '',
    storage,
    remark: '',
    domain: '',
    basePath: storage === FILE_STORAGE_TYPE.LOCAL ? './uploads' : '/uploads',
    host: '',
    port: storage === FILE_STORAGE_TYPE.SFTP ? 22 : 21,
    username: '',
    password: '',
    mode: 'Passive',
    endpoint: '',
    bucket: '',
    accessKey: '',
    accessSecret: '',
    enablePathStyleAccess: false,
    enablePublicAccess: true,
    region: '',
    paramName: 'file',
    jsonPath: '0.src',
    customHeader: '',
  }
}

/**
 * 校验可选自定义域名格式（留空放行；非空需以 http:// 或 https:// 开头）。
 *
 * @param value 原始域名字符串
 * @returns 格式合法返回 true
 */
function isOptionalHttpUrl(value: string): boolean {
  const trimmed = value.trim()
  if (!trimmed) return true
  if (!trimmed.startsWith('http://') && !trimmed.startsWith('https://')) {
    return false
  }
  try {
    const parsed = new URL(trimmed)
    return Boolean(parsed.host)
  } catch {
    return false
  }
}

/** 根据当前选中的存储器类型动态生成表单校验规则。 */
const formRules = computed<FormRules>(() => {
  const baseRules: FormRules = {
    name: [
      {
        required: true,
        message: '请输入配置名称',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
      { max: 64, message: '配置名称最多 64 个字符', trigger: ['blur', 'input'] },
    ],
    remark: [{ max: 256, message: '备注最多 256 个字符', trigger: ['blur', 'input'] }],
    domain: [
      {
        validator: (_rule, value: string) => {
          const val = (value ?? '').trim()
          if (
            formState.storage === FILE_STORAGE_TYPE.S3 &&
            formState.endpoint.includes('qiniucs.com') &&
            !val
          ) {
            return new Error('使用七牛云 S3 时必须填写自定义域名')
          }
          if (!isOptionalHttpUrl(val)) {
            return new Error('自定义域名须为合法的 http:// 或 https:// 地址')
          }
          return true
        },
        trigger: ['blur', 'input'],
      },
    ],
  }

  if (
    formState.storage === FILE_STORAGE_TYPE.LOCAL ||
    formState.storage === FILE_STORAGE_TYPE.FTP ||
    formState.storage === FILE_STORAGE_TYPE.SFTP
  ) {
    baseRules.basePath = [
      {
        required: true,
        message: '请输入存储基础路径',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
  }

  if (
    formState.storage === FILE_STORAGE_TYPE.FTP ||
    formState.storage === FILE_STORAGE_TYPE.SFTP
  ) {
    baseRules.host = [
      {
        required: true,
        message: '请输入服务器主机地址',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
    baseRules.port = [
      {
        required: true,
        type: 'number',
        min: 1,
        max: 65535,
        message: '端口号需在 1 到 65535 之间',
        trigger: ['blur', 'change'],
      },
    ]
    baseRules.username = [
      {
        required: true,
        message: '请输入登录用户名',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
    baseRules.password = [
      {
        required: true,
        message: '请输入登录密码',
        trigger: ['blur', 'input'],
      },
    ]
  }

  if (formState.storage === FILE_STORAGE_TYPE.S3) {
    baseRules.endpoint = [
      {
        required: true,
        message: '请输入 S3 节点地址（Endpoint）',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
    baseRules.bucket = [
      {
        required: true,
        message: '请输入存储桶（Bucket）名称',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
    baseRules.accessKey = [
      {
        required: true,
        message: '请输入 Access Key',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
    ]
    baseRules.accessSecret = [
      {
        required: true,
        message: '请输入 Access Secret',
        trigger: ['blur', 'input'],
      },
    ]
  }

  if (formState.storage === FILE_STORAGE_TYPE.CF_IMGBED) {
    baseRules.endpoint = [
      {
        required: true,
        message: '请输入图床上传 API 地址（如 https://img.example.com/upload?authCode=xxx）',
        trigger: ['blur', 'input'],
        transform: (v: string) => v.trim(),
      },
      {
        validator: (_rule, value: string) => {
          const val = (value ?? '').trim()
          if (!val) return true
          if (!isOptionalHttpUrl(val)) {
            return new Error('图床 API 地址须为合法的 http:// 或 https:// 地址')
          }
          return true
        },
        trigger: ['blur', 'input'],
      },
    ]
    baseRules.customHeader = [
      {
        validator: (_rule, value: string) => {
          const val = (value ?? '').trim()
          if (!val) return true
          try {
            const parsed = JSON.parse(val) as unknown
            if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
              return new Error('自定义请求头必须是 JSON 对象，例如 {"Authorization":"Bearer xxx"}')
            }
            return true
          } catch {
            return new Error('自定义请求头 JSON 格式有误')
          }
        },
        trigger: ['blur', 'input'],
      },
    ]
  }

  return baseRules
})

/**
 * 读取字符串类型的配置字段，空值时返回默认值。
 *
 * @param map 原始配置对象
 * @param key 字段名
 * @param fallback 默认值
 * @returns 字符串值
 */
function readStringField(map: FileClientConfigMap, key: string, fallback = ''): string {
  const value = map[key]
  return typeof value === 'string' ? value : fallback
}

/**
 * 读取数值类型的配置字段，非法值时返回默认值。
 *
 * @param map 原始配置对象
 * @param key 字段名
 * @param fallback 默认值
 * @returns 数值结果
 */
function readNumberField(map: FileClientConfigMap, key: string, fallback: number): number {
  const value = map[key]
  if (typeof value === 'number' && Number.isFinite(value)) return value
  if (typeof value === 'string' && value.trim()) {
    const parsed = Number(value)
    if (Number.isFinite(parsed)) return parsed
  }
  return fallback
}

/**
 * 读取布尔类型的配置字段，空值时返回默认值。
 *
 * @param map 原始配置对象
 * @param key 字段名
 * @param fallback 默认值
 * @returns 布尔值
 */
function readBooleanField(map: FileClientConfigMap, key: string, fallback: boolean): boolean {
  const value = map[key]
  return typeof value === 'boolean' ? value : fallback
}

/**
 * 根据存储配置生成适合列表展示的单行核心摘要文案。
 *
 * @param item 文件存储配置对象
 * @returns 可读的配置关键路径/端点摘要
 */
function formatConfigSummary(item: FileConfigItem): string {
  const cfg = item.config || {}
  switch (item.storage) {
    case FILE_STORAGE_TYPE.LOCAL: {
      const basePath = readStringField(cfg, 'basePath', './uploads')
      const domain = readStringField(cfg, 'domain')
      return domain ? `目录：${basePath} · 域名：${domain}` : `目录：${basePath} · 站内代理读取`
    }
    case FILE_STORAGE_TYPE.DB: {
      const domain = readStringField(cfg, 'domain')
      return domain ? `数据库二进制表 · 域名：${domain}` : '数据库 sys_file_content 表 · 站内代理读取'
    }
    case FILE_STORAGE_TYPE.FTP:
    case FILE_STORAGE_TYPE.SFTP: {
      const host = readStringField(cfg, 'host')
      const port = readNumberField(cfg, 'port', item.storage === FILE_STORAGE_TYPE.SFTP ? 22 : 21)
      const basePath = readStringField(cfg, 'basePath')
      return `${host}:${port}${basePath ? ` · ${basePath}` : ''}`
    }
    case FILE_STORAGE_TYPE.S3: {
      const bucket = readStringField(cfg, 'bucket')
      const endpoint = readStringField(cfg, 'endpoint')
      const isPublic = readBooleanField(cfg, 'enablePublicAccess', true)
      return `Bucket：${bucket} · ${endpoint} · ${isPublic ? '公开直链' : '私有代理'}`
    }
    case FILE_STORAGE_TYPE.CF_IMGBED: {
      const endpoint = readStringField(cfg, 'endpoint')
      const paramName = readStringField(cfg, 'paramName', 'file')
      const jsonPath = readStringField(cfg, 'jsonPath', '0.src')
      return `API：${endpoint} · 字段：${paramName} · 路径：${jsonPath}`
    }
    default:
      return ''
  }
}

/**
 * 按存储器类型返回对应的图标组件。
 *
 * @param storage 存储器类型编码
 * @returns Lucide 图标组件
 */
function getStorageIcon(storage: FileStorageType) {
  switch (storage) {
    case FILE_STORAGE_TYPE.CF_IMGBED:
      return Image
    case FILE_STORAGE_TYPE.S3:
      return Cloud
    case FILE_STORAGE_TYPE.DB:
      return Database
    case FILE_STORAGE_TYPE.FTP:
    case FILE_STORAGE_TYPE.SFTP:
      return Server
    default:
      return FolderOpen
  }
}

/**
 * 加载全部文件存储配置列表。
 *
 * @returns 异步加载完成的 Promise
 */
async function fetchConfigs(): Promise<void> {
  loading.value = true
  try {
    configs.value = await listFileConfigs()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载文件存储配置失败')
  } finally {
    loading.value = false
  }
}

/** 打开新增文件存储配置弹窗并重置表单为默认本地存储模板。 */
function openCreateModal(): void {
  editingId.value = null
  Object.assign(formState, createDefaultFormState(FILE_STORAGE_TYPE.LOCAL))
  modalVisible.value = true
}

/**
 * 打开编辑文件存储配置弹窗并回填目标配置项。
 *
 * @param item 待编辑的存储配置项
 */
function openEditModal(item: FileConfigItem): void {
  editingId.value = item.id
  const defaults = createDefaultFormState(item.storage)
  const cfg = item.config || {}
  const rawMode = readStringField(cfg, 'mode', 'Passive')
  const mode: FtpConnectionMode = rawMode === 'Active' ? 'Active' : 'Passive'

  Object.assign(formState, {
    ...defaults,
    name: item.name,
    storage: item.storage,
    remark: item.remark || '',
    domain: readStringField(cfg, 'domain', ''),
    basePath: readStringField(cfg, 'basePath', defaults.basePath),
    host: readStringField(cfg, 'host', ''),
    port: readNumberField(cfg, 'port', defaults.port),
    username: readStringField(cfg, 'username', ''),
    password: readStringField(cfg, 'password', ''),
    mode,
    endpoint: readStringField(cfg, 'endpoint', ''),
    bucket: readStringField(cfg, 'bucket', ''),
    accessKey: readStringField(cfg, 'accessKey', ''),
    accessSecret: readStringField(cfg, 'accessSecret', ''),
    enablePathStyleAccess: readBooleanField(cfg, 'enablePathStyleAccess', false),
    enablePublicAccess: readBooleanField(cfg, 'enablePublicAccess', true),
    region: readStringField(cfg, 'region', ''),
    paramName: readStringField(cfg, 'paramName', 'file'),
    jsonPath: readStringField(cfg, 'jsonPath', '0.src'),
    customHeader: readStringField(cfg, 'customHeader', ''),
  })
  modalVisible.value = true
}

/**
 * 切换新建表单中的存储器类型时，智能调整默认端口与默认路径。
 *
 * @param nextStorage 新选中的存储器类型编码
 */
function handleStorageTypeChange(nextStorage: FileStorageType): void {
  formState.storage = nextStorage
  if (nextStorage === FILE_STORAGE_TYPE.LOCAL && (!formState.basePath || formState.basePath === '/uploads')) {
    formState.basePath = './uploads'
  } else if (
    (nextStorage === FILE_STORAGE_TYPE.FTP || nextStorage === FILE_STORAGE_TYPE.SFTP) &&
    (!formState.basePath || formState.basePath === './uploads')
  ) {
    formState.basePath = '/uploads'
  }
  if (nextStorage === FILE_STORAGE_TYPE.FTP) {
    formState.port = 21
  } else if (nextStorage === FILE_STORAGE_TYPE.SFTP) {
    formState.port = 22
  }
}

/**
 * 按当前选中的存储器类型组装提交给后端的配置对象。
 *
 * @returns 对应存储器的规范化参数映射
 */
function buildConfigPayload(): FileClientConfigMap {
  switch (formState.storage) {
    case FILE_STORAGE_TYPE.DB:
      return {
        domain: formState.domain.trim(),
      }
    case FILE_STORAGE_TYPE.LOCAL:
      return {
        basePath: formState.basePath.trim(),
        domain: formState.domain.trim(),
      }
    case FILE_STORAGE_TYPE.FTP:
      return {
        basePath: formState.basePath.trim(),
        domain: formState.domain.trim(),
        host: formState.host.trim(),
        port: formState.port,
        username: formState.username.trim(),
        password: formState.password,
        mode: formState.mode,
      }
    case FILE_STORAGE_TYPE.SFTP:
      return {
        basePath: formState.basePath.trim(),
        domain: formState.domain.trim(),
        host: formState.host.trim(),
        port: formState.port,
        username: formState.username.trim(),
        password: formState.password,
      }
    case FILE_STORAGE_TYPE.S3:
      return {
        endpoint: formState.endpoint.trim(),
        domain: formState.domain.trim(),
        bucket: formState.bucket.trim(),
        accessKey: formState.accessKey.trim(),
        accessSecret: formState.accessSecret,
        enablePathStyleAccess: formState.enablePathStyleAccess,
        enablePublicAccess: formState.enablePublicAccess,
        region: formState.region.trim(),
      }
    case FILE_STORAGE_TYPE.CF_IMGBED:
      return {
        endpoint: formState.endpoint.trim(),
        paramName: formState.paramName.trim() || 'file',
        jsonPath: formState.jsonPath.trim() || '0.src',
        customHeader: formState.customHeader.trim(),
        domain: formState.domain.trim(),
      }
  }
}

/**
 * 校验并提交新增或更新存储配置请求，成功后刷新列表并关闭弹窗。
 *
 * @returns 异步提交完成的 Promise
 */
async function handleSubmit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  submitting.value = true
  try {
    const configPayload = buildConfigPayload()
    if (editingId.value) {
      await updateFileConfig(editingId.value, {
        name: formState.name.trim(),
        remark: formState.remark.trim(),
        config: configPayload,
      })
      toastSuccess('存储配置已更新并立即生效')
    } else {
      await createFileConfig({
        name: formState.name.trim(),
        storage: formState.storage,
        remark: formState.remark.trim(),
        config: configPayload,
      })
      toastSuccess('存储配置已创建')
    }
    modalVisible.value = false
    await fetchConfigs()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存存储配置失败')
  } finally {
    submitting.value = false
  }
}

/**
 * 将指定存储配置切换为全局主配置。
 *
 * @param item 目标存储配置项
 * @returns 异步切换完成的 Promise
 */
async function handleSetMaster(item: FileConfigItem): Promise<void> {
  if (item.master) return
  actionBusyId.value = item.id
  try {
    await setMasterFileConfig(item.id)
    toastSuccess(`已将「${item.name}」设为当前主存储配置`)
    await fetchConfigs()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '切换主配置失败')
  } finally {
    actionBusyId.value = null
  }
}

/**
 * 删除指定的非主文件存储配置。
 *
 * @param item 目标存储配置项
 * @returns 异步删除完成的 Promise
 */
async function handleDelete(item: FileConfigItem): Promise<void> {
  if (item.master) {
    toastWarning('当前主配置不可删除，请先切换其他配置为主配置')
    return
  }
  actionBusyId.value = item.id
  try {
    await deleteFileConfig(item.id)
    toastSuccess(`已删除存储配置「${item.name}」`)
    if (lastTestResult.value?.name === item.name) {
      lastTestResult.value = null
    }
    await fetchConfigs()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '删除存储配置失败')
  } finally {
    actionBusyId.value = null
  }
}

/**
 * 触发指定配置的真实测试图片上传并展示可访问的测试结果地址。
 *
 * @param item 待测试的存储配置项
 * @returns 异步测试完成的 Promise
 */
async function handleTest(item: FileConfigItem): Promise<void> {
  testingId.value = item.id
  try {
    const res = await testFileConfig(item.id)
    lastTestResult.value = {
      name: item.name,
      url: res.url,
    }
    toastSuccess(`「${item.name}」测试上传成功`)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '存储配置测试失败')
  } finally {
    testingId.value = null
  }
}

onMounted(() => {
  void fetchConfigs()
})
</script>

<template>
  <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
    <div class="mb-5 flex flex-wrap items-center justify-between gap-3 border-b border-line-subtle pb-4">
      <div class="flex items-center gap-2.5">
        <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-accent-soft text-accent-text">
          <HardDrive :size="16" />
        </span>
        <div>
          <h2 class="text-[15.5px] font-semibold text-ink-primary">文件存储配置</h2>
          <p class="text-[12.5px] text-ink-muted">
            支持 CloudFlare ImgBed 图床、本地磁盘、S3、数据库、FTP 与 SFTP；截图与图片自动重命名为 yyyyMMddHHmmss 时间戳格式
          </p>
        </div>
      </div>

      <NButton size="small" type="primary" secondary @click="openCreateModal">
        <template #icon><Plus :size="14" /></template>
        新增存储配置
      </NButton>
    </div>

    <!-- 最近一次测试上传结果横幅 -->
    <div
      v-if="lastTestResult"
      class="mb-4 flex flex-wrap items-center justify-between gap-2 rounded-card border border-accent-border bg-accent-soft/50 px-3.5 py-2.5 text-[12.5px]"
    >
      <div class="flex min-w-0 items-center gap-2 text-ink-primary">
        <CheckCircle2 :size="15" class="shrink-0 text-accent-text" />
        <span class="truncate">
          「{{ lastTestResult.name }}」测试上传成功：
          <code class="ml-1 font-mono text-[11.5px] text-accent-text">{{ lastTestResult.url }}</code>
        </span>
      </div>
      <a
        :href="lastTestResult.url"
        target="_blank"
        rel="noopener noreferrer"
        class="inline-flex shrink-0 items-center gap-1 font-medium text-accent-text hover:underline"
      >
        打开验证
        <ExternalLink :size="12.5" />
      </a>
    </div>

    <NSpin :show="loading">
      <div v-if="configs.length > 0" class="space-y-3">
        <div
          v-for="item in configs"
          :key="item.id"
          class="rounded-card border p-4 transition-colors"
          :class="
            item.master
              ? 'border-accent-border bg-accent-soft/25'
              : 'border-line-subtle bg-subtle/50 hover:border-line'
          "
        >
          <div class="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
            <div class="min-w-0 flex-1 space-y-1">
              <div class="flex flex-wrap items-center gap-2">
                <component
                  :is="getStorageIcon(item.storage)"
                  :size="15"
                  class="shrink-0 text-ink-secondary"
                />
                <span class="text-[14px] font-semibold text-ink-primary">
                  {{ item.name }}
                </span>
                <span
                  v-if="item.master"
                  class="inline-flex items-center gap-1 rounded-full border border-accent-border bg-accent-soft px-2 py-0.5 text-[11px] font-semibold text-accent-text"
                >
                  <Star :size="10.5" />
                  主配置
                </span>
                <span
                  class="inline-flex items-center rounded-full border border-line bg-elevated px-2 py-0.5 font-mono text-[11px] text-ink-muted"
                >
                  {{ item.storageLabel }} · {{ item.storageCode }}
                </span>
              </div>

              <p class="truncate font-mono text-[12px] text-ink-secondary">
                {{ formatConfigSummary(item) }}
              </p>
              <p v-if="item.remark" class="text-[12px] text-ink-muted">
                {{ item.remark }}
              </p>
            </div>

            <div class="flex shrink-0 flex-wrap items-center gap-1.5">
              <NButton
                v-if="!item.master"
                size="tiny"
                secondary
                type="primary"
                :loading="actionBusyId === item.id"
                @click="handleSetMaster(item)"
              >
                <template #icon><Star :size="12" /></template>
                设为主配置
              </NButton>

              <NButton
                size="tiny"
                secondary
                :loading="testingId === item.id"
                @click="handleTest(item)"
              >
                <template #icon><Play :size="12" /></template>
                测试
              </NButton>

              <NButton size="tiny" quaternary @click="openEditModal(item)">
                <template #icon><Pencil :size="12" /></template>
                编辑
              </NButton>

              <NPopconfirm
                :disabled="item.master"
                positive-text="确认删除"
                negative-text="取消"
                @positive-click="handleDelete(item)"
              >
                <template #trigger>
                  <NButton
                    size="tiny"
                    quaternary
                    type="error"
                    :disabled="item.master || actionBusyId === item.id"
                    :title="item.master ? '主配置不可删除，请先切换其他主配置' : '删除配置'"
                  >
                    <template #icon><Trash2 :size="12" /></template>
                    删除
                  </NButton>
                </template>
                删除后使用该配置的历史文件将无法通过站内接口读取，确定删除「{{ item.name }}」吗？
              </NPopconfirm>
            </div>
          </div>
        </div>
      </div>

      <div
        v-else-if="!loading"
        class="rounded-card border border-dashed border-line px-4 py-8 text-center"
      >
        <p class="text-[13px] font-medium text-ink-secondary">暂未配置任何文件存储器</p>
        <p class="mt-1 text-[12px] text-ink-faint">
          请点击右上角「新增存储配置」添加本地磁盘、S3 对象存储或其他存储方式
        </p>
      </div>
    </NSpin>

    <!-- 新增 / 编辑存储配置弹窗 -->
    <NModal
      v-model:show="modalVisible"
      preset="card"
      :title="isEditing ? '编辑文件存储配置' : '新增文件存储配置'"
      :style="{ width: 'min(620px, 94vw)' }"
      :mask-closable="!submitting"
    >
      <NForm
        ref="formRef"
        :model="formState"
        :rules="formRules"
        label-placement="top"
        :show-require-mark="true"
        @submit.prevent="handleSubmit"
      >
        <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
          <NFormItem path="name" label="配置名称">
            <NInput
              v-model:value="formState.name"
              placeholder="例如：阿里云 OSS 生产桶"
              maxlength="64"
              :disabled="submitting"
            />
          </NFormItem>

          <NFormItem path="storage" label="存储器类型">
            <NSelect
              :value="formState.storage"
              :options="storageSelectOptions"
              :disabled="isEditing || submitting"
              @update:value="handleStorageTypeChange"
            />
          </NFormItem>
        </div>

        <p
          v-if="currentStorageOption"
          class="-mt-2 mb-4 rounded-md bg-subtle/80 px-3 py-2 text-[12px] text-ink-muted"
        >
          {{ currentStorageOption.description }}
        </p>

        <!-- LOCAL / FTP / SFTP 基础路径 -->
        <NFormItem
          v-if="
            formState.storage === FILE_STORAGE_TYPE.LOCAL ||
            formState.storage === FILE_STORAGE_TYPE.FTP ||
            formState.storage === FILE_STORAGE_TYPE.SFTP
          "
          path="basePath"
          label="基础路径（Base Path）"
        >
          <NInput
            v-model:value="formState.basePath"
            :placeholder="
              formState.storage === FILE_STORAGE_TYPE.LOCAL
                ? '例如：./uploads 或 /data/uploads'
                : '例如：/uploads'
            "
            :disabled="submitting"
          />
        </NFormItem>

        <!-- FTP / SFTP 主机、端口、认证 -->
        <template
          v-if="
            formState.storage === FILE_STORAGE_TYPE.FTP ||
            formState.storage === FILE_STORAGE_TYPE.SFTP
          "
        >
          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-[minmax(0,1fr)_140px]">
            <NFormItem path="host" label="服务器主机（Host）">
              <NInput
                v-model:value="formState.host"
                placeholder="例如：127.0.0.1 或 files.example.com"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="port" label="端口（Port）">
              <NInputNumber
                v-model:value="formState.port"
                :min="1"
                :max="65535"
                :disabled="submitting"
                class="w-full"
              />
            </NFormItem>
          </div>

          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <NFormItem path="username" label="用户名">
              <NInput
                v-model:value="formState.username"
                placeholder="登录账号"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="password" label="密码">
              <NInput
                v-model:value="formState.password"
                type="password"
                show-password-on="click"
                placeholder="登录密码"
                :disabled="submitting"
              />
            </NFormItem>
          </div>

          <NFormItem v-if="formState.storage === FILE_STORAGE_TYPE.FTP" path="mode" label="连接模式">
            <NSelect
              v-model:value="formState.mode"
              :options="ftpModeOptions"
              :disabled="submitting"
            />
          </NFormItem>
        </template>

        <!-- S3 专属配置 -->
        <template v-if="formState.storage === FILE_STORAGE_TYPE.S3">
          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <NFormItem path="endpoint" label="节点地址（Endpoint）">
              <NInput
                v-model:value="formState.endpoint"
                placeholder="如 http://127.0.0.1:9000 或 oss-cn-hangzhou.aliyuncs.com"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="bucket" label="存储桶（Bucket）">
              <NInput
                v-model:value="formState.bucket"
                placeholder="例如：zhige-assets"
                :disabled="submitting"
              />
            </NFormItem>
          </div>

          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <NFormItem path="accessKey" label="Access Key">
              <NInput
                v-model:value="formState.accessKey"
                placeholder="访问密钥 Key"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="accessSecret" label="Access Secret">
              <NInput
                v-model:value="formState.accessSecret"
                type="password"
                show-password-on="click"
                placeholder="访问密钥 Secret"
                :disabled="submitting"
              />
            </NFormItem>
          </div>

          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <NFormItem path="region" label="区域（Region，可选）" :show-require-mark="false">
              <NInput
                v-model:value="formState.region"
                placeholder="留空自动识别（MinIO 可填 us-east-1）"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="domain" label="自定义域名（可选，七牛云必填）" :show-require-mark="false">
              <NInput
                v-model:value="formState.domain"
                placeholder="如 https://cdn.example.com"
                :disabled="submitting"
              />
            </NFormItem>
          </div>

          <div class="mb-4 grid grid-cols-1 gap-3 rounded-card border border-line-subtle bg-subtle/60 p-3.5 sm:grid-cols-2">
            <div class="flex items-center justify-between gap-2">
              <div>
                <div class="text-[12.5px] font-medium text-ink-primary">Path-Style 访问</div>
                <div class="text-[11.5px] text-ink-muted">MinIO / Silo 等自建服务建议开启</div>
              </div>
              <NSwitch v-model:value="formState.enablePathStyleAccess" :disabled="submitting" />
            </div>

            <div class="flex items-center justify-between gap-2">
              <div>
                <div class="text-[12.5px] font-medium text-ink-primary">公开直链访问</div>
                <div class="text-[11.5px] text-ink-muted">关闭时由后端代理读取私有桶，永不过期</div>
              </div>
              <NSwitch v-model:value="formState.enablePublicAccess" :disabled="submitting" />
            </div>
          </div>
        </template>

        <!-- 自定义 Web 图床专属配置（对齐 PicGo web-uploader） -->
        <template v-else-if="formState.storage === FILE_STORAGE_TYPE.CF_IMGBED">
          <NFormItem path="endpoint" label="API 地址（上传接口 URL）">
            <NInput
              v-model:value="formState.endpoint"
              placeholder="例如：https://你的域名/upload?authCode=你的密码"
              :disabled="submitting"
            />
          </NFormItem>

          <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <NFormItem path="paramName" label="POST 参数名" :show-require-mark="false">
              <NInput
                v-model:value="formState.paramName"
                placeholder="默认 file"
                :disabled="submitting"
              />
            </NFormItem>

            <NFormItem path="jsonPath" label="JSON 路径" :show-require-mark="false">
              <NInput
                v-model:value="formState.jsonPath"
                placeholder="默认 0.src（CloudFlare ImgBed）"
                :disabled="submitting"
              />
            </NFormItem>
          </div>

          <NFormItem path="customHeader" label="自定义请求头（JSON，可选）" :show-require-mark="false">
            <NInput
              v-model:value="formState.customHeader"
              type="textarea"
              :rows="2"
              placeholder='例如：{"Authorization": "Bearer 你的API_Token"}（已在 API 地址传 authCode 时可留空）'
              :disabled="submitting"
            />
          </NFormItem>

          <NFormItem path="domain" label="自定义 URL 前缀（可选）" :show-require-mark="false">
            <NInput
              v-model:value="formState.domain"
              placeholder="返回相对路径时自动拼接，留空默认使用 API 地址的根域名"
              :disabled="submitting"
            />
          </NFormItem>
        </template>

        <!-- 非 S3 / 非图床存储器的可选自定义域名 -->
        <NFormItem
          v-else
          path="domain"
          label="自定义访问域名（可选）"
          :show-require-mark="false"
        >
          <NInput
            v-model:value="formState.domain"
            placeholder="留空默认返回站内相对路径 /api/files/{id}/get/...（推荐）"
            :disabled="submitting"
          />
        </NFormItem>

        <NFormItem path="remark" label="备注说明（可选）" :show-require-mark="false">
          <NInput
            v-model:value="formState.remark"
            placeholder="便于区分用途的简短备注"
            maxlength="256"
            :disabled="submitting"
          />
        </NFormItem>

        <div class="flex justify-end gap-2 pt-2">
          <NButton :disabled="submitting" @click="modalVisible = false">取消</NButton>
          <NButton type="primary" :loading="submitting" attr-type="submit">
            {{ isEditing ? '保存修改' : '确认创建' }}
          </NButton>
        </div>
      </NForm>
    </NModal>
  </section>
</template>
