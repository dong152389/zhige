<script setup lang="ts">
/**
 * 知阁管理后台独立外壳布局组件。
 * 提供左侧后台导航栏（文档与目录、回收站、站点与存储设置）、顶部栏（品牌、移动端抽屉、返回门户、主题切换与账户退出）及主工作区容器。
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowUpRight,
  FileText,
  Home,
  LogOut,
  Menu,
  Settings,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  Trash2,
  X,
} from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastSuccess } from '@/utils/feedback'
import { getAvatarInitial } from '@/utils/format'

const props = withDefaults(
  defineProps<{
    /** 主工作区是否占满剩余视口高度且内部自行滚动（用于文档编辑工作台） */
    fullHeight?: boolean
  }>(),
  {
    fullHeight: false,
  },
)

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const mobileNavOpen = ref(false)

/** 管理后台左侧导航菜单项定义 */
interface AdminNavItem {
  key: 'notes' | 'recycle' | 'ai' | 'ai-policy' | 'settings'
  label: string
  to: string
  matchPrefix: string
}

const NAV_ITEMS: AdminNavItem[] = [
  {
    key: 'notes',
    label: '文档与目录',
    to: '/admin/notes',
    matchPrefix: '/admin/notes',
  },
  {
    key: 'recycle',
    label: '回收站',
    to: '/admin/recycle',
    matchPrefix: '/admin/recycle',
  },
  {
    key: 'ai',
    label: 'AI 与知识库',
    to: '/admin/ai',
    matchPrefix: '/admin/ai',
  },
  {
    key: 'ai-policy',
    label: '策略与限流',
    to: '/admin/ai-policy',
    matchPrefix: '/admin/ai-policy',
  },
  {
    key: 'settings',
    label: '站点与设置',
    to: '/admin/settings',
    matchPrefix: '/admin/settings',
  },
]

const displayName = computed(
  () =>
    authStore.user?.nickname ||
    authStore.user?.username ||
    siteStore.site.ownerNickname ||
    '站长',
)
const avatarUrl = computed(() => authStore.user?.avatarUrl || '')
const avatarInitial = computed(() => getAvatarInitial(displayName.value))

/**
 * 判断指定后台导航项是否处于当前激活路由。
 *
 * @param item 导航菜单项
 * @returns 处于激活态时返回 true
 */
function isNavActive(item: AdminNavItem): boolean {
  return route.path === item.matchPrefix || route.path.startsWith(`${item.matchPrefix}/`)
}

/**
 * 退出管理员登录并返回门户首页。
 *
 * @returns 异步登出与跳转完成后的 Promise
 */
async function handleLogout(): Promise<void> {
  await authStore.logout()
  siteStore.clearTopSections()
  toastSuccess('已退出登录')
  await router.replace('/login')
}

watch(
  () => route.fullPath,
  () => {
    mobileNavOpen.value = false
  },
)
</script>

<template>
  <div class="adm-shell">
    <!-- 后台顶部栏 -->
    <header class="adm-header">
      <div class="adm-header-left">
        <button
          type="button"
          class="adm-mobile-btn lg:hidden"
          aria-label="打开管理导航"
          @click="mobileNavOpen = !mobileNavOpen"
        >
          <Menu :size="17" :stroke-width="1.85" />
        </button>

        <RouterLink to="/admin/notes" class="adm-brand-link" title="管理后台">
          <BrandMark :size="22" :label="siteStore.site.title" show-label />
          <span class="adm-role-pill">
            <ShieldCheck :size="11.5" />
            <span>管理后台</span>
          </span>
        </RouterLink>
      </div>

      <div class="adm-header-right">
        <slot name="header-extra" />

        <RouterLink to="/" class="adm-portal-link" title="返回门户首页">
          <Home :size="13.5" />
          <span class="hidden sm:inline">返回门户</span>
          <ArrowUpRight :size="12.5" class="opacity-65" />
        </RouterLink>

        <ThemeToggle />

        <div class="adm-user-chip" :title="`${displayName}（当前登录管理员）`">
          <span class="adm-avatar">
            <img
              v-if="avatarUrl"
              :src="avatarUrl"
              :alt="displayName"
              class="h-full w-full rounded-full object-cover"
            />
            <span v-else>{{ avatarInitial }}</span>
          </span>
          <span class="hidden max-w-[100px] truncate text-[12.5px] font-medium text-ink-secondary md:inline">
            {{ displayName }}
          </span>
        </div>

        <button
          type="button"
          class="adm-logout-btn"
          title="退出登录"
          aria-label="退出登录"
          @click="handleLogout"
        >
          <LogOut :size="14" />
        </button>
      </div>
    </header>

    <!-- 下方主体：左导航 + 右工作区 -->
    <div class="adm-body" :class="{ 'is-full-height': props.fullHeight }">
      <aside class="adm-sidebar hidden lg:flex" aria-label="后台导航">
        <nav class="adm-nav">
          <div class="adm-nav-section-label">内容与站点管理</div>
          <RouterLink
            v-for="item in NAV_ITEMS"
            :key="item.key"
            :to="item.to"
            class="adm-nav-link"
            :class="{ 'is-active': isNavActive(item) }"
          >
            <FileText v-if="item.key === 'notes'" :size="15" :stroke-width="1.85" />
            <Trash2 v-else-if="item.key === 'recycle'" :size="15" :stroke-width="1.85" />
            <Sparkles v-else-if="item.key === 'ai'" :size="15" :stroke-width="1.85" />
            <SlidersHorizontal v-else-if="item.key === 'ai-policy'" :size="15" :stroke-width="1.85" />
            <Settings v-else :size="15" :stroke-width="1.85" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </nav>

        <div class="adm-sidebar-foot">
          <RouterLink to="/" class="adm-nav-link is-subtle">
            <Home :size="14.5" :stroke-width="1.85" />
            <span>浏览门户首页</span>
            <ArrowUpRight :size="12.5" class="ml-auto opacity-60" />
          </RouterLink>
        </div>
      </aside>

      <main class="adm-main" :class="{ 'is-full-height': props.fullHeight }">
        <slot />
      </main>
    </div>

    <!-- 移动端后台导航抽屉 -->
    <Teleport to="body">
      <Transition name="adm-drawer">
        <div
          v-if="mobileNavOpen"
          class="adm-drawer-backdrop lg:hidden"
          role="dialog"
          aria-modal="true"
          aria-label="管理后台导航"
          @click.self="mobileNavOpen = false"
        >
          <aside class="adm-drawer-panel">
            <div class="adm-drawer-head">
              <div class="flex items-center gap-2">
                <BrandMark :size="20" :label="siteStore.site.title" show-label />
                <span class="adm-role-pill">管理后台</span>
              </div>
              <button
                type="button"
                class="adm-drawer-close"
                aria-label="关闭导航"
                @click="mobileNavOpen = false"
              >
                <X :size="16" />
              </button>
            </div>

            <nav class="adm-nav p-3">
              <RouterLink
                v-for="item in NAV_ITEMS"
                :key="`m-${item.key}`"
                :to="item.to"
                class="adm-nav-link"
                :class="{ 'is-active': isNavActive(item) }"
              >
                <FileText v-if="item.key === 'notes'" :size="15" :stroke-width="1.85" />
                <Trash2 v-else-if="item.key === 'recycle'" :size="15" :stroke-width="1.85" />
                <Sparkles v-else-if="item.key === 'ai'" :size="15" :stroke-width="1.85" />
                <Settings v-else :size="15" :stroke-width="1.85" />
                <span>{{ item.label }}</span>
              </RouterLink>
            </nav>

            <div class="adm-sidebar-foot">
              <RouterLink to="/" class="adm-nav-link is-subtle">
                <Home :size="14.5" />
                <span>返回门户首页</span>
                <ArrowUpRight :size="12.5" class="ml-auto opacity-60" />
              </RouterLink>
            </div>
          </aside>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
.adm-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--zg-bg-page);
  color: var(--zg-text-primary);
}

.adm-header {
  position: sticky;
  top: 0;
  z-index: 40;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  height: 52px;
  padding: 0 14px;
  border-bottom: 1px solid var(--zg-border-default);
  background-color: var(--zg-header-bg);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  flex-shrink: 0;
}

@media (min-width: 640px) {
  .adm-header {
    padding: 0 18px;
  }
}

.adm-header-left,
.adm-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.adm-mobile-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  cursor: pointer;
}

.adm-mobile-btn:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.adm-brand-link {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  border-radius: 7px;
  padding: 2px 4px;
  transition: opacity 140ms var(--zg-ease);
}

.adm-brand-link:hover {
  opacity: 0.88;
}

.adm-role-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}

.adm-portal-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.adm-portal-link:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.adm-user-chip {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 30px;
  padding: 0 8px 0 3px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
}

.adm-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 999px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 11px;
  font-weight: 650;
  overflow: hidden;
  flex-shrink: 0;
}

.adm-logout-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-muted);
  cursor: pointer;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.adm-logout-btn:hover {
  border-color: var(--zg-callout-danger-border);
  background-color: var(--zg-callout-danger-bg);
  color: var(--zg-callout-danger-title);
}

.adm-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.adm-body.is-full-height {
  height: calc(100vh - 52px);
  overflow: hidden;
}

.adm-sidebar {
  width: 196px;
  flex-shrink: 0;
  flex-direction: column;
  justify-content: space-between;
  border-right: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  padding: 14px 10px 12px;
}

.adm-nav {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.adm-nav-section-label {
  padding: 2px 10px 8px;
  font-size: 11px;
  font-weight: 600;
  color: var(--zg-text-faint);
  letter-spacing: 0.02em;
}

.adm-nav-link {
  display: flex;
  align-items: center;
  gap: 9px;
  height: 36px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid transparent;
  color: var(--zg-text-secondary);
  font-size: 13px;
  font-weight: 500;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.adm-nav-link:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.adm-nav-link.is-active {
  background-color: var(--zg-accent-soft);
  border-color: var(--zg-accent-border);
  color: var(--zg-accent-text);
  font-weight: 600;
}

.adm-nav-link.is-subtle {
  font-size: 12.5px;
  color: var(--zg-text-muted);
}

.adm-sidebar-foot {
  padding-top: 10px;
  border-top: 1px solid var(--zg-border-subtle);
}

.adm-main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
}

.adm-main.is-full-height {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background-color: var(--zg-bg-canvas);
}

/* 移动端抽屉 */
.adm-drawer-backdrop {
  position: fixed;
  inset: 0;
  z-index: 95;
  background-color: var(--zg-overlay-bg);
  backdrop-filter: blur(4px);
}

.adm-drawer-panel {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: min(268px, 82vw);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  background-color: var(--zg-bg-elevated);
  border-right: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

.adm-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.adm-drawer-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 7px;
  border: 0;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
}

.adm-drawer-close:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.adm-drawer-enter-active,
.adm-drawer-leave-active {
  transition: opacity 180ms var(--zg-ease);
}

.adm-drawer-enter-from,
.adm-drawer-leave-to {
  opacity: 0;
}
</style>
