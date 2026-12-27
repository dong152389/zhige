<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowRight,
  BookOpen,
  FilePlus2,
  FileText,
  Folder,
  Lock,
  Search,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { createNoteNode } from '@/api/notes'
import { getHomeData } from '@/api/site'
import SiteLayout from '@/layouts/SiteLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { HomeData } from '@/types/site'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDate, formatWordCount, getAvatarInitial } from '@/utils/format'

const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const loading = ref(true)
const errorMessage = ref('')
const home = ref<HomeData | null>(null)
const creatingNote = ref(false)

const site = computed(() => home.value?.site ?? siteStore.site)
const startReadTarget = computed(() =>
  home.value?.firstDocSlug ? `/notes/${encodeURIComponent(home.value.firstDocSlug)}` : '/notes',
)
const ownerInitial = computed(() => getAvatarInitial(site.value.ownerNickname))

async function loadHome(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    const data = await getHomeData()
    home.value = data
    siteStore.applySiteInfo(data.site)
  } catch (error: unknown) {
    errorMessage.value = error instanceof ApiError ? error.message : '加载首页内容失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function handleCreateFirstNote(): Promise<void> {
  if (creatingNote.value) return
  creatingNote.value = true
  try {
    const created = await createNoteNode({
      nodeType: 'DOC',
      title: '未命名笔记',
      visibility: 'PUBLIC',
    })
    toastSuccess('已创建新笔记')
    await router.push({
      path: `/notes/${encodeURIComponent(created.slug)}`,
      query: { edit: '1', _r: String(Date.now()) },
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '新建笔记失败')
  } finally {
    creatingNote.value = false
  }
}

watch(
  () => authStore.isAuthenticated,
  () => {
    void loadHome()
  },
)

onMounted(() => {
  void loadHome()
})
</script>

<template>
  <SiteLayout v-slot="{ openSearch }">
    <!-- 极简精致 Hero -->
    <section class="home-hero border-b border-line-subtle">
      <div class="mx-auto max-w-[1000px] px-4 py-16 sm:px-6 sm:py-24">
        <div class="mx-auto flex max-w-[680px] flex-col items-center text-center">
          <!-- 作者与统计微徽标 -->
          <div class="mb-6 inline-flex items-center gap-2.5 rounded-full border border-line bg-elevated/85 px-3 py-1.5 text-[12.5px] text-ink-secondary shadow-soft backdrop-blur-sm">
            <span class="inline-flex h-5 w-5 items-center justify-center overflow-hidden rounded-full bg-accent-soft text-[10.5px] font-semibold text-accent-text">
              <img
                v-if="site.ownerAvatarUrl"
                :src="site.ownerAvatarUrl"
                :alt="site.ownerNickname"
                class="h-full w-full object-cover"
              />
              <template v-else>{{ ownerInitial }}</template>
            </span>
            <span class="font-medium text-ink-primary">{{ site.ownerNickname }}</span>
            <span class="text-ink-faint">·</span>
            <span class="font-mono text-[12px] text-ink-muted">
              {{ home ? `${home.totalPublishedDocs} 篇笔记` : '个人知识库' }}
            </span>
          </div>

          <h1 class="text-[clamp(2rem,4.5vw,3.1rem)] font-bold leading-[1.14] tracking-[-0.032em] text-ink-primary">
            {{ site.title }}
          </h1>

          <p class="mt-4 max-w-[540px] text-[16px] leading-[1.72] text-ink-secondary sm:text-[17px]">
            {{ site.tagline || '记录思考、工程实践与系统设计笔记。' }}
          </p>

          <p
            v-if="site.ownerBio"
            class="mt-2.5 max-w-[480px] text-[13.5px] leading-[1.6] text-ink-muted"
          >
            {{ site.ownerBio }}
          </p>

          <!-- 操作按钮组 -->
          <div class="mt-8 flex flex-wrap items-center justify-center gap-3">
            <RouterLink
              :to="startReadTarget"
              class="inline-flex h-10 items-center gap-2 rounded-control bg-accent px-5 text-[14px] font-semibold text-[var(--zg-text-on-accent)] shadow-soft transition-colors hover:bg-accent-hover"
            >
              <BookOpen :size="15.5" :stroke-width="2" />
              开始阅读
              <ArrowRight :size="15" />
            </RouterLink>

            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-control border border-line bg-elevated px-4 text-[13.5px] font-medium text-ink-secondary transition-colors cursor-pointer hover:border-line-strong hover:text-ink-primary"
              @click="openSearch"
            >
              <Search :size="14.5" />
              搜索笔记
              <kbd class="ml-1 rounded border border-line bg-subtle px-1.5 py-0.5 font-mono text-[10.5px] text-ink-faint">
                Ctrl K
              </kbd>
            </button>

            <button
              v-if="authStore.isAuthenticated"
              type="button"
              :disabled="creatingNote"
              class="inline-flex h-10 items-center gap-1.5 rounded-control border border-accent-border bg-accent-soft px-4 text-[13.5px] font-medium text-accent-text transition-colors cursor-pointer hover:bg-[var(--zg-accent-soft-hover)] disabled:opacity-50"
              @click="handleCreateFirstNote"
            >
              <FilePlus2 :size="15" />
              写一篇新笔记
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- 主内容区域 -->
    <div class="mx-auto max-w-[1000px] px-4 py-12 sm:px-6 sm:py-16">
      <!-- 错误态 -->
      <div
        v-if="errorMessage && !loading"
        class="rounded-card border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-10 text-center"
      >
        <p class="text-[14px] text-[var(--zg-callout-danger-title)]">{{ errorMessage }}</p>
        <button
          type="button"
          class="mt-4 inline-flex h-9 items-center rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-primary cursor-pointer hover:border-line-strong"
          @click="loadHome"
        >
          重新加载
        </button>
      </div>

      <!-- 首次加载骨架 -->
      <div v-else-if="loading && !home" class="space-y-12">
        <div class="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div v-for="n in 3" :key="n" class="h-[92px] rounded-card border border-line bg-subtle animate-pulse" />
        </div>
        <div class="space-y-4">
          <div v-for="n in 4" :key="n" class="h-[96px] rounded-card border border-line bg-subtle animate-pulse" />
        </div>
      </div>

      <template v-else-if="home">
        <!-- 顶层目录导览 -->
        <section v-if="home.topCategories.length > 0" class="mb-14">
          <div class="mb-5 flex items-end justify-between gap-4">
            <div>
              <h2 class="text-[17px] font-semibold tracking-tight text-ink-primary">目录导览</h2>
              <p class="mt-0.5 text-[13px] text-ink-muted">按顶层专题快速进入对应章节</p>
            </div>
            <RouterLink
              to="/notes"
              class="inline-flex items-center gap-1 text-[13px] font-medium text-accent-text transition-colors hover:text-accent-hover"
            >
              完整目录
              <ArrowRight :size="13.5" />
            </RouterLink>
          </div>

          <div class="grid grid-cols-1 gap-3.5 sm:grid-cols-2 lg:grid-cols-3">
            <RouterLink
              v-for="cat in home.topCategories"
              :key="cat.id"
              :to="cat.firstDocSlug ? `/notes/${encodeURIComponent(cat.firstDocSlug)}` : '/notes'"
              class="home-cat-card group"
            >
              <div class="flex items-start justify-between gap-3">
                <span class="home-cat-icon">
                  <Folder v-if="cat.nodeType === 'GROUP'" :size="16" :stroke-width="1.85" />
                  <FileText v-else :size="16" :stroke-width="1.85" />
                </span>
                <span class="rounded-full bg-muted px-2 py-0.5 font-mono text-[11px] font-medium text-ink-muted">
                  {{ cat.docCount }} 篇
                </span>
              </div>

              <div class="mt-3.5 flex items-center justify-between gap-2">
                <h3 class="truncate text-[14.5px] font-semibold text-ink-primary transition-colors group-hover:text-accent-text">
                  {{ cat.title }}
                </h3>
                <ArrowRight
                  :size="14"
                  class="shrink-0 text-ink-faint transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-accent-text"
                />
              </div>
            </RouterLink>
          </div>
        </section>

        <!-- 最新文章流 -->
        <section>
          <div class="mb-5 flex items-end justify-between gap-4">
            <div>
              <h2 class="text-[17px] font-semibold tracking-tight text-ink-primary">最新文章</h2>
              <p class="mt-0.5 text-[13px] text-ink-muted">近期更新与发布的笔记沉淀</p>
            </div>
            <span v-if="home.recentDocs.length > 0" class="font-mono text-[12px] text-ink-faint">
              {{ home.totalPublishedDocs }} 篇已发布
            </span>
          </div>

          <div v-if="home.recentDocs.length > 0" class="divide-y divide-line-subtle rounded-card border border-line bg-elevated">
            <RouterLink
              v-for="doc in home.recentDocs"
              :key="doc.id"
              :to="`/notes/${encodeURIComponent(doc.slug)}`"
              class="home-article-row group"
            >
              <div class="flex flex-wrap items-center gap-2 text-[12px] text-ink-faint">
                <span v-if="doc.parentPath.length > 0" class="inline-flex items-center gap-1">
                  <template v-for="(seg, idx) in doc.parentPath" :key="`${doc.id}-p-${idx}`">
                    <span class="rounded bg-subtle px-1.5 py-0.5 text-[11.5px] text-ink-muted">{{ seg }}</span>
                    <span v-if="idx < doc.parentPath.length - 1" class="opacity-50">/</span>
                  </template>
                </span>
                <span
                  v-if="authStore.isAuthenticated && doc.visibility === 'PRIVATE'"
                  class="inline-flex items-center gap-1 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[10.5px] font-medium text-[var(--zg-callout-warning-title)]"
                >
                  <Lock :size="10" />
                  私密
                </span>
              </div>

              <div class="mt-2 flex items-start justify-between gap-4">
                <div class="min-w-0 flex-1">
                  <h3 class="text-[16px] font-semibold leading-[1.4] tracking-tight text-ink-primary transition-colors group-hover:text-accent-text">
                    {{ doc.title }}
                  </h3>
                  <p
                    v-if="doc.excerpt"
                    class="mt-1.5 line-clamp-2 text-[13.5px] leading-[1.65] text-ink-secondary"
                  >
                    {{ doc.excerpt }}
                  </p>
                </div>
                <ArrowRight
                  :size="15"
                  class="mt-1 shrink-0 text-ink-faint opacity-0 transition-all duration-150 group-hover:translate-x-0.5 group-hover:text-accent-text group-hover:opacity-100"
                />
              </div>

              <div class="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1 font-mono text-[11.5px] text-ink-faint">
                <span>{{ formatDate(doc.lastPublishedAt || doc.updatedAt) }}</span>
                <span>·</span>
                <span>{{ formatWordCount(doc.wordCount) }}</span>
              </div>
            </RouterLink>
          </div>

          <!-- 空状态 -->
          <div
            v-else
            class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-16 text-center"
          >
            <span class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-muted text-ink-faint">
              <FileText :size="20" />
            </span>
            <h3 class="mt-4 text-[15px] font-semibold text-ink-primary">还没有已发布的文章</h3>
            <p class="mt-1.5 max-w-[360px] text-[13px] leading-[1.6] text-ink-muted">
              {{
                authStore.isAuthenticated
                  ? '点击下方按钮创建第一篇笔记，编写并发布后即会出现在这里。'
                  : '站长正在整理内容，请稍后再来看看。'
              }}
            </p>
            <button
              v-if="authStore.isAuthenticated"
              type="button"
              :disabled="creatingNote"
              class="mt-5 inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] cursor-pointer transition-colors hover:bg-accent-hover disabled:opacity-50"
              @click="handleCreateFirstNote"
            >
              <FilePlus2 :size="14.5" />
              新建第一篇笔记
            </button>
          </div>
        </section>
      </template>
    </div>
  </SiteLayout>
</template>

<style scoped>
.home-hero {
  background-image: var(--zg-hero-glow), radial-gradient(var(--zg-grid-dot) 1px, transparent 1px);
  background-size: 100% 100%, 24px 24px;
  background-position: top center, center;
}

.home-cat-card {
  display: flex;
  flex-direction: column;
  padding: 16px 18px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  transition: border-color 150ms var(--zg-ease), background-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease);
}

.home-cat-card:hover {
  border-color: var(--zg-accent-border);
  box-shadow: var(--zg-shadow-card);
}

.home-cat-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  border: 1px solid var(--zg-accent-border);
}

.home-article-row {
  display: block;
  padding: 20px 22px;
  transition: background-color 140ms var(--zg-ease);
}

.home-article-row:hover {
  background-color: var(--zg-bg-subtle);
}

.home-article-row:first-child {
  border-top-left-radius: var(--zg-radius-lg);
  border-top-right-radius: var(--zg-radius-lg);
}

.home-article-row:last-child {
  border-bottom-left-radius: var(--zg-radius-lg);
  border-bottom-right-radius: var(--zg-radius-lg);
}
</style>
