<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import {
  NAlert,
  NButton,
  NDataTable,
  NInput,
  NInputNumber,
  NSelect,
  NSwitch,
  NTag,
  useDialog,
  type DataTableColumns,
  type PaginationProps,
} from 'naive-ui'
import {
  Ban,
  CheckCircle2,
  ExternalLink,
  Eye,
  Heart,
  RefreshCw,
  RotateCcw,
  Save,
  Search,
  ShieldBan,
  ShieldCheck,
  Sparkles,
  Star,
} from 'lucide-vue-next'
import AdminLayout, { type AdminSection } from '@/layouts/AdminLayout.vue'
import {
  getAdminConfigs,
  listAdminBooks,
  listAdminUsers,
  updateAdminConfigs,
  updateBookGovernance,
  updateUserStatus,
} from '@/api/admin'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { SysConfigItem } from '@/types/api'
import type { SysConfigUpdateItem, UserProfile } from '@/types/auth'
import {
  BOOK_CATEGORY_LABELS,
  BOOK_VISIBILITY_META,
  type AdminBookItem,
  type BookAuditStatus,
} from '@/types/kb'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime, getAvatarInitial } from '@/utils/format'
import { formatCompactCount } from '@/utils/kb'

const authStore = useAuthStore()
const dialog = useDialog()

const activeSection = ref<AdminSection>('users')

// ============ 用户治理 ============
const usersLoading = ref(false)
const usersError = ref('')
const users = ref<UserProfile[]>([])
const userTotal = ref(0)
const userQuery = reactive({
  page: 1,
  size: 10,
  keyword: '',
  status: null as number | null,
})
const statusUpdatingId = ref<string | null>(null)

const statusOptions = [
  { label: '全部状态', value: -1 },
  { label: '正常', value: 1 },
  { label: '已封禁', value: 0 },
]

const statusSelectValue = computed<number>({
  get: () => (userQuery.status === null ? -1 : userQuery.status),
  set: (value: number) => {
    userQuery.status = value === -1 ? null : value
  },
})

async function fetchUsers(): Promise<void> {
  usersLoading.value = true
  usersError.value = ''
  try {
    const res = await listAdminUsers({
      page: userQuery.page,
      size: userQuery.size,
      keyword: userQuery.keyword,
      status: userQuery.status,
    })
    users.value = res.records
    userTotal.value = res.total
  } catch (error: unknown) {
    usersError.value = error instanceof ApiError ? error.message : '加载用户列表失败'
  } finally {
    usersLoading.value = false
  }
}

function handleSearchUsers(): void {
  userQuery.page = 1
  void fetchUsers()
}

function handleResetUserFilters(): void {
  userQuery.keyword = ''
  userQuery.status = null
  userQuery.page = 1
  void fetchUsers()
}

function confirmToggleUserStatus(user: UserProfile): void {
  const isBanning = user.status === 1
  const nextStatus: 0 | 1 = isBanning ? 0 : 1
  const name = user.nickname || user.username

  dialog.warning({
    title: isBanning ? '确认封禁该用户？' : '确认解封该用户？',
    content: isBanning
      ? `封禁后「${name}」（@${user.username}）将立即被写入黑名单，无法继续登录或调用受保护接口。`
      : `解封后「${name}」（@${user.username}）将恢复正常登录与使用权限。`,
    positiveText: isBanning ? '确认封禁' : '确认解封',
    negativeText: '取消',
    onPositiveClick: async () => {
      statusUpdatingId.value = user.id
      try {
        await updateUserStatus(user.id, nextStatus)
        toastSuccess(isBanning ? `已封禁 ${name}` : `已解封 ${name}`)
        await fetchUsers()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
      } finally {
        statusUpdatingId.value = null
      }
    },
  })
}

const userColumns = computed<DataTableColumns<UserProfile>>(() => [
  {
    title: '用户',
    key: 'user',
    minWidth: 210,
    render: (row) => {
      const display = row.nickname || row.username
      return h('div', { class: 'flex items-center gap-2.5 min-w-0' }, [
        h(
          'span',
          {
            class:
              'inline-flex h-8 w-8 shrink-0 items-center justify-center overflow-hidden rounded-full border border-accent-border bg-accent-soft text-[12px] font-semibold text-accent-text',
          },
          row.avatarUrl
            ? h('img', { src: row.avatarUrl, alt: display, class: 'h-full w-full object-cover' })
            : getAvatarInitial(display),
        ),
        h('div', { class: 'min-w-0' }, [
          h('div', { class: 'truncate text-[13.5px] font-medium text-ink-primary' }, display),
          h('div', { class: 'truncate font-mono text-[11.5px] text-ink-faint' }, `@${row.username}`),
        ]),
      ])
    },
  },
  {
    title: '邮箱',
    key: 'email',
    minWidth: 190,
    ellipsis: { tooltip: true },
  },
  {
    title: '角色',
    key: 'role',
    width: 96,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: row.role === 'ADMIN' ? 'info' : 'default',
        },
        { default: () => (row.role === 'ADMIN' ? '管理员' : '普通用户') },
      ),
  },
  {
    title: '状态',
    key: 'status',
    width: 92,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: row.status === 1 ? 'success' : 'error',
        },
        { default: () => (row.status === 1 ? '正常' : '已封禁') },
      ),
  },
  {
    title: '注册时间',
    key: 'createdAt',
    width: 152,
    render: (row) =>
      h('span', { class: 'font-mono text-[12px] text-ink-muted' }, formatDateTime(row.createdAt)),
  },
  {
    title: '操作',
    key: 'actions',
    width: 120,
    align: 'right',
    render: (row) => {
      const isSelf = row.id === authStore.user?.id
      if (isSelf) {
        return h('span', { class: 'text-[12px] text-ink-faint' }, '当前账号')
      }
      const isBanning = row.status === 1
      return h(
        NButton,
        {
          size: 'small',
          secondary: true,
          type: isBanning ? 'error' : 'success',
          loading: statusUpdatingId.value === row.id,
          disabled: statusUpdatingId.value !== null && statusUpdatingId.value !== row.id,
          onClick: () => confirmToggleUserStatus(row),
        },
        {
          icon: () => h(isBanning ? ShieldBan : ShieldCheck, { size: 13.5 }),
          default: () => (isBanning ? '封禁' : '解封'),
        },
      )
    },
  },
])

const pagination = computed<PaginationProps>(() => ({
  page: userQuery.page,
  pageSize: userQuery.size,
  itemCount: userTotal.value,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  onChange: (page: number) => {
    userQuery.page = page
    void fetchUsers()
  },
  onUpdatePageSize: (pageSize: number) => {
    userQuery.size = pageSize
    userQuery.page = 1
    void fetchUsers()
  },
}))

// ============ 系统配置 ============
const configLoading = ref(false)
const configSaving = ref(false)
const configLoaded = ref(false)
const configError = ref('')
const rawConfigs = ref<SysConfigItem[]>([])

const configDraft = reactive({
  registrationEnabled: true,
  maxImageMb: 10,
})

const configSnapshot = reactive({
  registrationEnabled: true,
  maxImageMb: 10,
})

const extraConfigs = computed(() =>
  rawConfigs.value.filter(
    (item) =>
      item.configKey !== 'registration.enabled' && item.configKey !== 'upload.max_image_mb',
  ),
)

const isConfigDirty = computed(
  () =>
    configDraft.registrationEnabled !== configSnapshot.registrationEnabled ||
    configDraft.maxImageMb !== configSnapshot.maxImageMb,
)

const lastConfigUpdatedAt = computed(() => {
  const timestamps = rawConfigs.value
    .map((item) => item.updatedAt)
    .filter((ts): ts is string => Boolean(ts))
  if (timestamps.length === 0) return ''
  return timestamps.sort().at(-1) ?? ''
})

function applyConfigsToDraft(items: SysConfigItem[]): void {
  const map = new Map(items.map((item) => [item.configKey, item.configValue]))
  const regVal = (map.get('registration.enabled') ?? 'true').trim().toLowerCase()
  const maxMbRaw = Number(map.get('upload.max_image_mb') ?? '10')
  const maxMbVal = Number.isFinite(maxMbRaw) && maxMbRaw > 0 ? Math.round(maxMbRaw) : 10

  configDraft.registrationEnabled = regVal === 'true'
  configDraft.maxImageMb = maxMbVal
  configSnapshot.registrationEnabled = regVal === 'true'
  configSnapshot.maxImageMb = maxMbVal
}

async function fetchConfigs(): Promise<void> {
  configLoading.value = true
  configError.value = ''
  try {
    const items = await getAdminConfigs()
    rawConfigs.value = items
    applyConfigsToDraft(items)
    configLoaded.value = true
  } catch (error: unknown) {
    configError.value = error instanceof ApiError ? error.message : '加载系统配置失败'
  } finally {
    configLoading.value = false
  }
}

function resetConfigDraft(): void {
  configDraft.registrationEnabled = configSnapshot.registrationEnabled
  configDraft.maxImageMb = configSnapshot.maxImageMb
}

async function handleSaveConfigs(): Promise<void> {
  configError.value = ''
  const clampedMaxMb = Math.min(100, Math.max(1, Math.round(configDraft.maxImageMb || 10)))
  configDraft.maxImageMb = clampedMaxMb

  const updates: SysConfigUpdateItem[] = [
    {
      configKey: 'registration.enabled',
      configValue: String(configDraft.registrationEnabled),
    },
    {
      configKey: 'upload.max_image_mb',
      configValue: String(clampedMaxMb),
    },
  ]

  configSaving.value = true
  try {
    await updateAdminConfigs(updates)
    toastSuccess('系统配置已保存并立即生效')
    await fetchConfigs()
  } catch (error: unknown) {
    configError.value = error instanceof ApiError ? error.message : '保存系统配置失败'
  } finally {
    configSaving.value = false
  }
}

// ============ 知识库治理 ============
const booksLoading = ref(false)
const booksLoaded = ref(false)
const booksError = ref('')
const adminBooks = ref<AdminBookItem[]>([])
const bookTotal = ref(0)
const bookUpdatingId = ref<string | null>(null)
const bookQuery = reactive({
  page: 1,
  size: 10,
  keyword: '',
  visibility: 'ALL',
  auditStatus: 'ALL',
})

const bookVisibilityOptions = [
  { label: '全部可见性', value: 'ALL' },
  { label: '公开', value: 'PUBLIC' },
  { label: '加密', value: 'PASSWORD' },
  { label: '私有', value: 'PRIVATE' },
]

const bookAuditOptions = [
  { label: '全部审核', value: 'ALL' },
  { label: '正常', value: 'NORMAL' },
  { label: '已下架', value: 'TAKEDOWN' },
]

async function fetchAdminBooks(): Promise<void> {
  booksLoading.value = true
  booksError.value = ''
  try {
    const res = await listAdminBooks({
      page: bookQuery.page,
      size: bookQuery.size,
      keyword: bookQuery.keyword,
      visibility: bookQuery.visibility === 'ALL' ? null : bookQuery.visibility,
      auditStatus: bookQuery.auditStatus === 'ALL' ? null : bookQuery.auditStatus,
    })
    adminBooks.value = res.records
    bookTotal.value = res.total
    booksLoaded.value = true
  } catch (error: unknown) {
    booksError.value = error instanceof ApiError ? error.message : '加载知识库治理列表失败'
  } finally {
    booksLoading.value = false
  }
}

function handleSearchBooks(): void {
  bookQuery.page = 1
  void fetchAdminBooks()
}

function handleResetBookFilters(): void {
  bookQuery.keyword = ''
  bookQuery.visibility = 'ALL'
  bookQuery.auditStatus = 'ALL'
  bookQuery.page = 1
  void fetchAdminBooks()
}

async function handleToggleFeatured(book: AdminBookItem): Promise<void> {
  if (bookUpdatingId.value) return
  const nextFeatured = !book.isFeatured
  bookUpdatingId.value = book.id
  try {
    await updateBookGovernance(book.id, { isFeatured: nextFeatured })
    toastSuccess(nextFeatured ? `已置顶推荐「${book.name}」` : `已取消推荐「${book.name}」`)
    await fetchAdminBooks()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '更新推荐状态失败')
  } finally {
    bookUpdatingId.value = null
  }
}

function confirmToggleAuditStatus(book: AdminBookItem): void {
  const isTakingDown = book.auditStatus === 'NORMAL'
  const nextStatus: BookAuditStatus = isTakingDown ? 'TAKEDOWN' : 'NORMAL'

  dialog.warning({
    title: isTakingDown ? '确认违规下架该知识库？' : '确认恢复上架该知识库？',
    content: isTakingDown
      ? `下架后「${book.name}」（@${book.ownerUsername}/${book.slug}）将立即从发现广场与全文检索索引移除，仅作者本人可在工作台管理。`
      : `恢复上架后「${book.name}」（@${book.ownerUsername}/${book.slug}）将按其可见性重新开放访问与检索。`,
    positiveText: isTakingDown ? '确认下架' : '确认恢复',
    negativeText: '取消',
    onPositiveClick: async () => {
      bookUpdatingId.value = book.id
      try {
        await updateBookGovernance(book.id, { auditStatus: nextStatus })
        toastSuccess(isTakingDown ? `已下架「${book.name}」` : `已恢复上架「${book.name}」`)
        await fetchAdminBooks()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
      } finally {
        bookUpdatingId.value = null
      }
    },
  })
}

const bookColumns = computed<DataTableColumns<AdminBookItem>>(() => [
  {
    title: '知识库',
    key: 'book',
    minWidth: 230,
    render: (row) => {
      const readerHref = `/@${encodeURIComponent(row.ownerUsername)}/${encodeURIComponent(row.slug)}`
      return h('div', { class: 'min-w-0' }, [
        h(
          'a',
          {
            href: readerHref,
            target: '_blank',
            rel: 'noopener noreferrer',
            class:
              'inline-flex max-w-full items-center gap-1 text-[13.5px] font-medium text-ink-primary transition-colors hover:text-accent-text',
          },
          [
            h('span', { class: 'truncate' }, row.name),
            h(ExternalLink, { size: 12, class: 'shrink-0 text-ink-faint' }),
          ],
        ),
        h(
          'div',
          { class: 'mt-0.5 flex items-center gap-2 text-[11.5px] text-ink-faint' },
          [
            h('span', { class: 'truncate font-mono' }, `/${row.slug}`),
            h(
              'span',
              { class: 'shrink-0 rounded bg-muted px-1.5 py-0.5 text-[10.5px] text-ink-secondary' },
              BOOK_CATEGORY_LABELS[row.category] || '其他',
            ),
          ],
        ),
      ])
    },
  },
  {
    title: '作者',
    key: 'owner',
    minWidth: 140,
    render: (row) =>
      h(
        'a',
        {
          href: `/@${encodeURIComponent(row.ownerUsername)}`,
          target: '_blank',
          rel: 'noopener noreferrer',
          class: 'block min-w-0 transition-colors hover:text-accent-text',
        },
        [
          h('div', { class: 'truncate text-[13px] font-medium text-ink-primary' }, row.ownerNickname || row.ownerUsername),
          h('div', { class: 'truncate font-mono text-[11.5px] text-ink-faint' }, `@${row.ownerUsername}`),
        ],
      ),
  },
  {
    title: '可见性 / 广场',
    key: 'visibility',
    width: 138,
    render: (row) =>
      h('div', { class: 'flex flex-col items-start gap-1' }, [
        h(
          NTag,
          {
            size: 'small',
            bordered: false,
            type: BOOK_VISIBILITY_META[row.visibility].tagType,
          },
          { default: () => BOOK_VISIBILITY_META[row.visibility].label },
        ),
        h(
          'span',
          { class: 'text-[11px] text-ink-faint' },
          row.visibility === 'PUBLIC' ? (row.showInPlaza ? '展示在广场' : '未上广场') : '不参与广场',
        ),
      ]),
  },
  {
    title: '数据统计',
    key: 'stats',
    width: 138,
    render: (row) =>
      h('div', { class: 'flex items-center gap-2.5 text-[12px] text-ink-muted font-mono' }, [
        h('span', { class: 'inline-flex items-center gap-1', title: '点赞' }, [
          h(Heart, { size: 12, class: 'text-ink-faint' }),
          formatCompactCount(row.likeCount),
        ]),
        h('span', { class: 'inline-flex items-center gap-1', title: '收藏' }, [
          h(Star, { size: 12, class: 'text-ink-faint' }),
          formatCompactCount(row.starCount),
        ]),
        h('span', { class: 'inline-flex items-center gap-1', title: '浏览' }, [
          h(Eye, { size: 12, class: 'text-ink-faint' }),
          formatCompactCount(row.viewCount),
        ]),
      ]),
  },
  {
    title: '推荐',
    key: 'isFeatured',
    width: 96,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: row.isFeatured ? 'info' : 'default',
        },
        { default: () => (row.isFeatured ? '置顶推荐' : '普通') },
      ),
  },
  {
    title: '审核状态',
    key: 'auditStatus',
    width: 92,
    render: (row) =>
      h(
        NTag,
        {
          size: 'small',
          bordered: false,
          type: row.auditStatus === 'NORMAL' ? 'success' : 'error',
        },
        { default: () => (row.auditStatus === 'NORMAL' ? '正常' : '已下架') },
      ),
  },
  {
    title: '更新时间',
    key: 'updatedAt',
    width: 146,
    render: (row) =>
      h('span', { class: 'font-mono text-[12px] text-ink-muted' }, formatDateTime(row.updatedAt)),
  },
  {
    title: '操作',
    key: 'actions',
    width: 210,
    align: 'right',
    render: (row) => {
      const isBusy = bookUpdatingId.value === row.id
      const isOtherBusy = bookUpdatingId.value !== null && !isBusy
      const isTakingDown = row.auditStatus === 'NORMAL'

      return h('div', { class: 'flex items-center justify-end gap-1.5' }, [
        h(
          NButton,
          {
            size: 'small',
            secondary: true,
            type: row.isFeatured ? 'default' : 'info',
            loading: isBusy,
            disabled: isOtherBusy,
            onClick: () => void handleToggleFeatured(row),
          },
          {
            icon: () => h(Sparkles, { size: 13 }),
            default: () => (row.isFeatured ? '取消推荐' : '置顶推荐'),
          },
        ),
        h(
          NButton,
          {
            size: 'small',
            secondary: true,
            type: isTakingDown ? 'error' : 'success',
            disabled: bookUpdatingId.value !== null,
            onClick: () => confirmToggleAuditStatus(row),
          },
          {
            icon: () => h(isTakingDown ? Ban : CheckCircle2, { size: 13 }),
            default: () => (isTakingDown ? '违规下架' : '恢复上架'),
          },
        ),
      ])
    },
  },
])

const bookPagination = computed<PaginationProps>(() => ({
  page: bookQuery.page,
  pageSize: bookQuery.size,
  itemCount: bookTotal.value,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  onChange: (page: number) => {
    bookQuery.page = page
    void fetchAdminBooks()
  },
  onUpdatePageSize: (pageSize: number) => {
    bookQuery.size = pageSize
    bookQuery.page = 1
    void fetchAdminBooks()
  },
}))

watch(activeSection, (section) => {
  if (section === 'config' && !configLoaded.value && !configLoading.value) {
    void fetchConfigs()
  }
  if (section === 'books' && !booksLoaded.value && !booksLoading.value) {
    void fetchAdminBooks()
  }
})

onMounted(() => {
  void fetchUsers()
})
</script>

<template>
  <AdminLayout v-model:active-section="activeSection">
    <!-- 用户管理 -->
    <div v-if="activeSection === 'users'" class="rounded-card border border-line bg-elevated p-6 shadow-soft">
      <div class="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <div class="flex items-center gap-2.5">
            <h1 class="text-[18px] font-semibold tracking-tight text-ink-primary">用户管理</h1>
            <span class="rounded-full bg-muted px-2 py-0.5 font-mono text-[11.5px] font-medium text-ink-muted">
              {{ userTotal }} 位用户
            </span>
          </div>
          <p class="mt-1 text-[13px] text-ink-muted">
            检索平台注册用户并执行实时封禁/解封（封禁立即写入 Redis 黑名单拦截）。
          </p>
        </div>

        <NButton size="small" secondary :loading="usersLoading" @click="fetchUsers">
          <template #icon><RefreshCw :size="13.5" /></template>
          刷新
        </NButton>
      </div>

      <div class="mt-5 flex flex-col gap-2.5 sm:flex-row sm:items-center">
        <NInput
          v-model:value="userQuery.keyword"
          placeholder="搜索用户名、昵称或邮箱"
          clearable
          class="sm:max-w-[280px]"
          @keydown.enter="handleSearchUsers"
          @clear="handleSearchUsers"
        >
          <template #prefix>
            <Search :size="14" class="text-ink-faint" />
          </template>
        </NInput>

        <NSelect
          v-model:value="statusSelectValue"
          :options="statusOptions"
          class="sm:w-[140px]"
          @update:value="handleSearchUsers"
        />

        <div class="flex items-center gap-2">
          <NButton type="primary" size="medium" @click="handleSearchUsers">查询</NButton>
          <NButton secondary size="medium" @click="handleResetUserFilters">
            <template #icon><RotateCcw :size="13.5" /></template>
            重置
          </NButton>
        </div>
      </div>

      <NAlert
        v-if="usersError"
        type="error"
        :show-icon="true"
        closable
        class="mt-4"
        @close="usersError = ''"
      >
        {{ usersError }}
      </NAlert>

      <div class="mt-5 overflow-x-auto">
        <NDataTable
          :columns="userColumns"
          :data="users"
          :loading="usersLoading"
          :pagination="pagination"
          :remote="true"
          :row-key="(row: UserProfile) => row.id"
          :scroll-x="820"
          :bordered="false"
        />
      </div>
    </div>

    <!-- 系统配置 -->
    <div v-else-if="activeSection === 'config'" class="rounded-card border border-line bg-elevated p-6 shadow-soft">
      <div class="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h1 class="text-[18px] font-semibold tracking-tight text-ink-primary">系统配置</h1>
          <p class="mt-1 text-[13px] text-ink-muted">
            实时维护 <code>sys_config</code> 全局运行开关，保存后立即对全站生效。
          </p>
        </div>
        <NButton size="small" secondary :loading="configLoading" @click="fetchConfigs">
          <template #icon><RefreshCw :size="13.5" /></template>
          重新读取
        </NButton>
      </div>

      <NAlert
        v-if="configError"
        type="error"
        :show-icon="true"
        closable
        class="mt-4"
        @close="configError = ''"
      >
        {{ configError }}
      </NAlert>

      <div v-if="configLoading && !configLoaded" class="mt-6 space-y-3 animate-pulse">
        <div class="h-[80px] rounded-control border border-line bg-subtle/60" />
        <div class="h-[80px] rounded-control border border-line bg-subtle/60" />
      </div>

      <div v-else class="mt-6 space-y-4">
        <div class="flex flex-col gap-3 rounded-control border border-line bg-subtle/60 px-4 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div class="text-[14px] font-medium text-ink-primary">开放新用户注册</div>
            <div class="mt-0.5 text-[12.5px] text-ink-muted">
              配置键 <code>registration.enabled</code> · 关闭后注册与验证码接口统一返回 <code>40303</code>。
            </div>
          </div>
          <NSwitch
            v-model:value="configDraft.registrationEnabled"
            :disabled="configSaving"
            class="shrink-0"
          />
        </div>

        <div class="flex flex-col gap-3 rounded-control border border-line bg-subtle/60 px-4 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div class="text-[14px] font-medium text-ink-primary">单张图片上传上限</div>
            <div class="mt-0.5 text-[12.5px] text-ink-muted">
              配置键 <code>upload.max_image_mb</code> · 允许范围 1–100 MB（M3 图片上传模块实时读取）。
            </div>
          </div>
          <div class="flex shrink-0 items-center gap-2">
            <NInputNumber
              v-model:value="configDraft.maxImageMb"
              :min="1"
              :max="100"
              :step="1"
              :precision="0"
              :disabled="configSaving"
              class="w-[128px]"
            >
              <template #suffix>MB</template>
            </NInputNumber>
          </div>
        </div>

        <div
          v-for="item in extraConfigs"
          :key="item.configKey"
          class="flex items-center justify-between gap-4 rounded-control border border-line-subtle bg-subtle/40 px-4 py-3 text-[13px]"
        >
          <div class="min-w-0">
            <div class="font-mono text-[12.5px] text-ink-primary">{{ item.configKey }}</div>
            <div v-if="item.description" class="mt-0.5 text-[12px] text-ink-muted">
              {{ item.description }}
            </div>
          </div>
          <span class="shrink-0 rounded bg-muted px-2 py-0.5 font-mono text-[12px] text-ink-secondary">
            {{ item.configValue }}
          </span>
        </div>

        <div class="flex flex-col gap-3 border-t border-line-subtle pt-4 sm:flex-row sm:items-center sm:justify-between">
          <span class="text-[12px] text-ink-faint">
            {{
              lastConfigUpdatedAt
                ? `最近更新时间：${formatDateTime(lastConfigUpdatedAt)}`
                : '配置项修改后需点击保存生效'
            }}
          </span>

          <div class="flex items-center gap-2">
            <NButton
              secondary
              :disabled="!isConfigDirty || configSaving"
              @click="resetConfigDraft"
            >
              还原
            </NButton>
            <NButton
              type="primary"
              :loading="configSaving"
              :disabled="!isConfigDirty && configLoaded"
              @click="handleSaveConfigs"
            >
              <template #icon><Save :size="14.5" /></template>
              保存配置
            </NButton>
          </div>
        </div>
      </div>
    </div>

    <!-- 知识库治理 -->
    <div v-else class="rounded-card border border-line bg-elevated p-6 shadow-soft">
      <div class="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <div class="flex items-center gap-2.5">
            <h1 class="text-[18px] font-semibold tracking-tight text-ink-primary">知识库治理</h1>
            <span class="rounded-full bg-muted px-2 py-0.5 font-mono text-[11.5px] font-medium text-ink-muted">
              {{ bookTotal }} 个知识库
            </span>
          </div>
          <p class="mt-1 text-[13px] text-ink-muted">
            管理知识库的广场置顶推荐（<code>is_featured</code>）与违规下架/恢复（<code>audit_status</code>），下架后同步移出广场与检索索引。
          </p>
        </div>

        <NButton size="small" secondary :loading="booksLoading" @click="fetchAdminBooks">
          <template #icon><RefreshCw :size="13.5" /></template>
          刷新
        </NButton>
      </div>

      <div class="mt-5 flex flex-col gap-2.5 sm:flex-row sm:flex-wrap sm:items-center">
        <NInput
          v-model:value="bookQuery.keyword"
          placeholder="搜索知识库名称、Slug 或作者"
          clearable
          class="sm:max-w-[260px]"
          @keydown.enter="handleSearchBooks"
          @clear="handleSearchBooks"
        >
          <template #prefix>
            <Search :size="14" class="text-ink-faint" />
          </template>
        </NInput>

        <NSelect
          v-model:value="bookQuery.visibility"
          :options="bookVisibilityOptions"
          class="sm:w-[132px]"
          @update:value="handleSearchBooks"
        />

        <NSelect
          v-model:value="bookQuery.auditStatus"
          :options="bookAuditOptions"
          class="sm:w-[132px]"
          @update:value="handleSearchBooks"
        />

        <div class="flex items-center gap-2">
          <NButton type="primary" size="medium" @click="handleSearchBooks">查询</NButton>
          <NButton secondary size="medium" @click="handleResetBookFilters">
            <template #icon><RotateCcw :size="13.5" /></template>
            重置
          </NButton>
        </div>
      </div>

      <NAlert
        v-if="booksError"
        type="error"
        :show-icon="true"
        closable
        class="mt-4"
        @close="booksError = ''"
      >
        {{ booksError }}
      </NAlert>

      <div class="mt-5 overflow-x-auto">
        <NDataTable
          :columns="bookColumns"
          :data="adminBooks"
          :loading="booksLoading"
          :pagination="bookPagination"
          :remote="true"
          :row-key="(row: AdminBookItem) => row.id"
          :scroll-x="1180"
          :bordered="false"
        />
      </div>
    </div>
  </AdminLayout>
</template>
