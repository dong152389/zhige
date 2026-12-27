<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NTag } from 'naive-ui'
import {
  ArrowLeft,
  BookOpen,
  Calendar,
  Heart,
  RefreshCw,
  Settings,
  Star,
  UserX,
} from 'lucide-vue-next'
import PlazaLayout from '@/layouts/PlazaLayout.vue'
import { ApiError } from '@/api/http'
import { getPublicUserProfile } from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { ErrorCode } from '@/types/api'
import type { PublicUserProfile } from '@/types/auth'
import { formatDate, getAvatarInitial } from '@/utils/format'

const route = useRoute()
const authStore = useAuthStore()

const username = computed(() => String(route.params.username ?? '').trim())
const loading = ref(true)
const notFound = ref(false)
const errorMessage = ref('')
const profile = ref<PublicUserProfile | null>(null)
const avatarLoadFailed = ref(false)

let requestSeq = 0

const isSelf = computed(
  () => Boolean(authStore.user && profile.value && authStore.user.username === profile.value.username),
)

const displayName = computed(() => profile.value?.nickname || profile.value?.username || username.value)
const showAvatarImage = computed(() =>
  Boolean(profile.value?.avatarUrl?.trim() && !avatarLoadFailed.value),
)

const categoryLabels: Record<string, string> = {
  TECH: '技术工程',
  DESIGN: '产品设计',
  AI: 'AI 与数据',
  OPS: '运维架构',
  NOTE: '读书随笔',
  OTHER: '综合专栏',
}

function getCategoryLabel(category: string): string {
  return categoryLabels[category] || category || '知识库'
}

async function loadProfile(): Promise<void> {
  const currentUsername = username.value
  const seq = ++requestSeq
  loading.value = true
  notFound.value = false
  errorMessage.value = ''
  avatarLoadFailed.value = false

  if (!currentUsername) {
    profile.value = null
    notFound.value = true
    loading.value = false
    return
  }

  try {
    const data = await getPublicUserProfile(currentUsername)
    if (seq !== requestSeq) return
    profile.value = data
    document.title = `${data.nickname || data.username} (@${data.username}) · 知阁`
  } catch (error: unknown) {
    if (seq !== requestSeq) return
    profile.value = null
    if (
      error instanceof ApiError &&
      (error.status === 404 || error.code === ErrorCode.NOT_FOUND)
    ) {
      notFound.value = true
    } else {
      errorMessage.value = error instanceof ApiError ? error.message : '加载作者主页失败，请稍后重试'
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

watch(username, () => {
  void loadProfile()
}, { immediate: true })
</script>

<template>
  <PlazaLayout>
    <div class="mx-auto max-w-[1040px] px-4 py-10 sm:px-6 sm:py-12">
      <!-- 加载骨架 -->
      <div v-if="loading" class="space-y-6 animate-pulse">
        <div class="rounded-card border border-line bg-elevated p-6 sm:p-8">
          <div class="flex items-center gap-5">
            <div class="h-[72px] w-[72px] rounded-full bg-muted" />
            <div class="flex-1 space-y-2.5">
              <div class="h-5 w-44 rounded bg-muted" />
              <div class="h-3.5 w-28 rounded bg-muted" />
              <div class="h-3.5 w-2/3 max-w-[420px] rounded bg-muted" />
            </div>
          </div>
        </div>
        <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div
            v-for="idx in 3"
            :key="idx"
            class="h-[220px] rounded-card border border-line bg-elevated p-5"
          >
            <div class="h-24 rounded-control bg-muted" />
            <div class="mt-4 h-4 w-3/4 rounded bg-muted" />
            <div class="mt-2 h-3 w-full rounded bg-muted" />
          </div>
        </div>
      </div>

      <!-- 404 作者不存在 -->
      <div
        v-else-if="notFound"
        class="mx-auto flex max-w-[520px] flex-col items-center rounded-card border border-line bg-elevated px-6 py-16 text-center shadow-soft"
      >
        <span
          class="inline-flex h-12 w-12 items-center justify-center rounded-card border border-line bg-muted text-ink-muted"
        >
          <UserX :size="22" />
        </span>
        <p class="mt-4 font-mono text-[12.5px] font-semibold text-accent-text">404</p>
        <h1 class="mt-1 text-[20px] font-semibold tracking-tight text-ink-primary">
          未找到作者 @{{ username }}
        </h1>
        <p class="mt-2 text-[13.5px] leading-[1.65] text-ink-muted">
          该用户可能尚未注册、已更改用户名，或账号当前不可访问。
        </p>
        <RouterLink
          to="/"
          class="mt-6 inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13.5px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
        >
          <ArrowLeft :size="14" />
          返回发现广场
        </RouterLink>
      </div>

      <!-- 网络错误 -->
      <div
        v-else-if="errorMessage"
        class="mx-auto flex max-w-[520px] flex-col items-center rounded-card border border-line bg-elevated px-6 py-16 text-center shadow-soft"
      >
        <h1 class="text-[18px] font-semibold text-ink-primary">加载失败</h1>
        <p class="mt-2 text-[13.5px] text-ink-muted">{{ errorMessage }}</p>
        <NButton class="mt-5" type="primary" @click="loadProfile">
          <template #icon><RefreshCw :size="14" /></template>
          重试
        </NButton>
      </div>

      <!-- 作者主页内容 -->
      <template v-else-if="profile">
        <section class="rounded-card border border-line bg-elevated p-6 shadow-soft sm:p-8">
          <div class="flex flex-col gap-5 sm:flex-row sm:items-start sm:justify-between">
            <div class="flex flex-col gap-4 sm:flex-row sm:items-center sm:gap-5">
              <div
                class="flex h-[76px] w-[76px] shrink-0 items-center justify-center overflow-hidden rounded-full border border-accent-border bg-accent-soft text-[26px] font-semibold text-accent-text"
              >
                <img
                  v-if="showAvatarImage"
                  :src="profile.avatarUrl"
                  :alt="displayName"
                  class="h-full w-full object-cover"
                  @error="avatarLoadFailed = true"
                />
                <span v-else>{{ getAvatarInitial(displayName) }}</span>
              </div>

              <div class="min-w-0">
                <div class="flex flex-wrap items-baseline gap-2.5">
                  <h1 class="text-[22px] font-semibold tracking-tight text-ink-primary">
                    {{ displayName }}
                  </h1>
                  <span class="font-mono text-[13px] text-ink-faint">@{{ profile.username }}</span>
                </div>

                <p class="mt-2 max-w-[580px] text-[14px] leading-[1.65] text-ink-secondary">
                  {{ profile.bio || '这位作者很低调，还没有填写个人简介。' }}
                </p>

                <div class="mt-3.5 flex flex-wrap items-center gap-4 text-[12.5px] text-ink-muted">
                  <span class="inline-flex items-center gap-1.5">
                    <Calendar :size="13.5" class="text-ink-faint" />
                    加入于 {{ formatDate(profile.createdAt) }}
                  </span>
                  <span class="inline-flex items-center gap-1.5">
                    <BookOpen :size="13.5" class="text-ink-faint" />
                    {{ profile.publicBookCount }} 个公开知识库
                  </span>
                </div>
              </div>
            </div>

            <RouterLink
              v-if="isSelf"
              to="/workspace/settings"
              class="inline-flex h-9 shrink-0 items-center gap-1.5 rounded-control border border-line bg-subtle px-3.5 text-[13px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
            >
              <Settings :size="14" />
              编辑资料
            </RouterLink>
          </div>
        </section>

        <!-- 公开知识库列表 -->
        <section class="mt-8">
          <div class="mb-4 flex items-center justify-between gap-3">
            <div class="flex items-center gap-2">
              <h2 class="text-[16px] font-semibold tracking-tight text-ink-primary">公开知识库</h2>
              <span
                class="rounded-full bg-muted px-2 py-0.5 font-mono text-[11.5px] font-medium text-ink-muted"
              >
                {{ profile.books.length }}
              </span>
            </div>
            <RouterLink
              to="/"
              class="text-[13px] font-medium text-accent-text transition-colors hover:text-accent-hover"
            >
              浏览发现广场
            </RouterLink>
          </div>

          <div
            v-if="profile.books.length === 0"
            class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-16 text-center"
          >
            <span
              class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-accent-soft text-accent-text"
            >
              <BookOpen :size="20" />
            </span>
            <p class="mt-3.5 text-[14.5px] font-medium text-ink-primary">暂无公开知识库</p>
            <p class="mt-1 text-[13px] text-ink-muted">
              {{
                isSelf
                  ? '在工作台新建知识库并将可见性设为「公开」，即可展示在此处。'
                  : '这位作者尚未公开发布任何知识库。'
              }}
            </p>
            <RouterLink
              v-if="isSelf"
              to="/workspace"
              class="mt-5 inline-flex h-9 items-center rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
            >
              前往工作台
            </RouterLink>
          </div>

          <div v-else class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            <RouterLink
              v-for="book in profile.books"
              :key="book.id"
              :to="`/@${profile.username}/${book.slug}`"
              class="group flex flex-col overflow-hidden rounded-card border border-line bg-elevated shadow-soft transition-all hover:border-accent-border hover:shadow-card"
            >
              <div class="relative aspect-[16/9] w-full overflow-hidden border-b border-line-subtle bg-subtle">
                <img
                  v-if="book.coverUrl"
                  :src="book.coverUrl"
                  :alt="book.name"
                  class="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
                />
                <div
                  v-else
                  class="flex h-full w-full items-center justify-center zg-dot-bg text-accent-text/60"
                >
                  <BookOpen :size="28" :stroke-width="1.5" />
                </div>
                <NTag
                  size="small"
                  :bordered="false"
                  class="absolute left-3 top-3 backdrop-blur-sm bg-elevated/85"
                >
                  {{ getCategoryLabel(book.category) }}
                </NTag>
              </div>

              <div class="flex flex-1 flex-col p-4">
                <h3
                  class="truncate text-[15px] font-semibold tracking-tight text-ink-primary transition-colors group-hover:text-accent-text"
                >
                  {{ book.name }}
                </h3>
                <p class="mt-1.5 line-clamp-2 flex-1 text-[13px] leading-[1.6] text-ink-muted">
                  {{ book.description || '暂无知识库简介' }}
                </p>

                <div class="mt-4 flex items-center justify-between border-t border-line-subtle pt-3 text-[12px] text-ink-faint">
                  <div class="flex items-center gap-3">
                    <span class="inline-flex items-center gap-1">
                      <Heart :size="12.5" />
                      {{ book.likeCount }}
                    </span>
                    <span class="inline-flex items-center gap-1">
                      <Star :size="12.5" />
                      {{ book.starCount }}
                    </span>
                  </div>
                  <span>{{ formatDate(book.updatedAt) }}</span>
                </div>
              </div>
            </RouterLink>
          </div>
        </section>
      </template>
    </div>
  </PlazaLayout>
</template>
