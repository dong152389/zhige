<script setup lang="ts">
/**
 * 全站顶部导航栏组件。
 * 展示站点品牌标识、动态一级专题（含二级悬浮/点击下拉与溢出「更多」折叠）、自定义安全外链、搜索触发器、主题切换与账户菜单。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowRight,
  Check,
  ChevronDown,
  ExternalLink,
  Folder,
  Menu,
  PanelRight,
  Search,
  Sparkles,
} from 'lucide-vue-next'
import AccountMenu from '@/components/common/AccountMenu.vue'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { useAiStore } from '@/stores/ai'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { SiteNavLink } from '@/types/site'
import type { TopSectionItem, TopSectionSubGroup } from '@/utils/docTree'
import { isSafeExternalUrl } from '@/utils/format'
import { getHueStyle } from '@/utils/palette'

const MAX_VISIBLE_SECTIONS = 6
const HOVER_CLOSE_DELAY_MS = 140

withDefaults(
  defineProps<{
    /** 是否在移动端/平板端显示左侧目录抽屉触发按钮。 */
    showSidebarToggle?: boolean
    /** 预留兼容属性；全站顶栏现已统一采用全宽流式布局以自适应大分辨率并消除路由切换水平位移。 */
    fluid?: boolean
  }>(),
  {
    showSidebarToggle: false,
    fluid: false,
  },
)

const emit = defineEmits<{
  (e: 'open-search'): void
  (e: 'toggle-sidebar'): void
}>()

const route = useRoute()
const router = useRouter()
const aiStore = useAiStore()
const authStore = useAuthStore()
const siteStore = useSiteStore()

/** 允许在顶栏展示 AI 助手入口的门户路由集合 */
const PORTAL_AI_ROUTE_NAMES = new Set(['home', 'notes-index', 'note-detail'])

/** 当前顶栏是否应展示 AI 停靠分栏切换按钮 */
const showHeaderAiToggle = computed(() => {
  const name = typeof route.name === 'string' ? route.name : ''
  return (
    authStore.isAuthenticated &&
    !authStore.mustChangeCredentials &&
    PORTAL_AI_ROUTE_NAMES.has(name) &&
    aiStore.meta.enabled &&
    !aiStore.editorActive
  )
})

const navRootRef = ref<HTMLElement | null>(null)
const compactMenuRef = ref<HTMLElement | null>(null)
const openMenuId = ref<string | null>(null)
let hoverCloseTimer: number | null = null

const isHomeActive = computed(() => route.path === '/')
const isNotesActive = computed(() => route.path === '/notes' || route.path.startsWith('/notes/'))
const topSections = computed(() => siteStore.headerTopSections)
const visibleSections = computed(() => topSections.value.slice(0, MAX_VISIBLE_SECTIONS))
const overflowSections = computed(() => topSections.value.slice(MAX_VISIBLE_SECTIONS))

const safeNavLinks = computed<SiteNavLink[]>(() =>
  (siteStore.site.navLinks ?? []).filter(
    (item) => item.title.trim().length > 0 && isSafeExternalUrl(item.url),
  ),
)

const hasActiveSection = computed(() =>
  topSections.value.some((sec) => sec.id === siteStore.activeSectionId),
)
const hasOverflowSectionActive = computed(() =>
  overflowSections.value.some((sec) => sec.id === siteStore.activeSectionId),
)

/** 当前处于激活态的溢出专题对应的局部色相样式变量对象。 */
const activeOverflowSectionStyle = computed(() => {
  const active = overflowSections.value.find((sec) => sec.id === siteStore.activeSectionId)
  return active ? getHueStyle(active.title) : undefined
})

/**
 * 计算一级专题或二级子目录对应的跳转路由目标。
 *
 * @param section 专题或子目录节点信息
 * @param fallbackSlug 目录无首篇文档时回退使用的父专题 Slug
 * @returns 路由路径字符串或包含专题查询参数的路由对象
 */
function getSectionTarget(section: TopSectionItem | TopSectionSubGroup, fallbackSlug?: string): string | { path: string; query: { section: string } } {
  if (section.firstDocSlug) {
    return `/notes/${encodeURIComponent(section.firstDocSlug)}`
  }
  return { path: '/notes', query: { section: fallbackSlug || section.slug } }
}

/**
 * 生成一级专题下最多前 3 个子分组的摘要预览文本。
 *
 * @param section 一级专题信息
 * @returns 以斜杠分隔的子分组名称预览字符串
 */
function getSubPreview(section: TopSectionItem): string {
  if (!section.subGroups.length) return ''
  return section.subGroups
    .slice(0, 3)
    .map((sub) => sub.title)
    .join(' / ')
}

/** 清理悬停延迟关闭定时器。 */
function clearHoverCloseTimer(): void {
  if (hoverCloseTimer !== null) {
    window.clearTimeout(hoverCloseTimer)
    hoverCloseTimer = null
  }
}

/** 立即关闭所有已展开的导航下拉菜单。 */
function closeAllMenus(): void {
  clearHoverCloseTimer()
  openMenuId.value = null
}

/**
 * 点击顶栏品牌标识时关闭所有已展开的导航下拉菜单；
 * 若当前已处于无查询参数的首页，则平滑滚动回页面顶部。
 */
function handleLogoClick(): void {
  closeAllMenus()
  if (route.path === '/' && Object.keys(route.query).length === 0) {
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }
}

/**
 * 鼠标移入导航项时取消延迟关闭并打开对应下拉面板。
 *
 * @param menuId 导航菜单唯一标识
 */
function handleHoverEnter(menuId: string): void {
  clearHoverCloseTimer()
  openMenuId.value = menuId
}

/**
 * 鼠标移出导航项时延迟关闭对应下拉面板，避免移动至浮层时闪烁。
 *
 * @param menuId 导航菜单唯一标识
 */
function handleHoverLeave(menuId: string): void {
  clearHoverCloseTimer()
  hoverCloseTimer = window.setTimeout(() => {
    hoverCloseTimer = null
    if (openMenuId.value === menuId) {
      openMenuId.value = null
    }
  }, HOVER_CLOSE_DELAY_MS)
}

/**
 * 切换指定下拉菜单的展开与收起状态。
 *
 * @param menuId 导航菜单唯一标识
 */
function toggleMenu(menuId: string): void {
  clearHoverCloseTimer()
  openMenuId.value = openMenuId.value === menuId ? null : menuId
}

/**
 * 关闭菜单并跳转至指定一级专题。
 *
 * @param section 目标一级专题
 * @returns 路由导航完成后的 Promise
 */
async function navigateSection(section: TopSectionItem): Promise<void> {
  closeAllMenus()
  await router.push(getSectionTarget(section))
}

/**
 * 关闭菜单并跳转至指定一级专题下的二级子分组。
 *
 * @param section 所属一级专题
 * @param sub 目标二级子分组
 * @returns 路由导航完成后的 Promise
 */
async function navigateSubGroup(
  section: TopSectionItem,
  sub: TopSectionSubGroup,
): Promise<void> {
  closeAllMenus()
  await router.push(getSectionTarget(sub, section.slug))
}

/**
 * 判断专题下拉面板是否需要右对齐，避免居中排布后的导航浮层在右侧溢出视口。
 * 双列宽面板在居中导航下更易触达右边缘，处于第 3 项起或后半段时切换为右对齐；
 * 单列面板在可见专题不少于 4 个且位于末尾两项时右对齐。
 *
 * @param index 专题在可见列表中的索引
 * @param subCount 该专题下的二级子分组数量
 * @returns 需要右对齐时返回 true
 */
function shouldAlignRight(index: number, subCount: number): boolean {
  const total = visibleSections.value.length
  if (subCount >= 6) {
    return index >= 2 || (total >= 2 && index >= Math.floor(total / 2))
  }
  return total >= 4 && index >= total - 2
}

/**
 * 监听文档点击事件，点击导航区域外时关闭展开的下拉面板。
 *
 * @param event 原生鼠标点击事件
 */
function handleDocumentClick(event: MouseEvent): void {
  if (!openMenuId.value) return
  const target = event.target as Node | null
  if (!target) return
  const insideDesktop = Boolean(navRootRef.value?.contains(target))
  const insideCompact = Boolean(compactMenuRef.value?.contains(target))
  if (!insideDesktop && !insideCompact) {
    closeAllMenus()
  }
}

/**
 * 监听键盘事件，按下 Escape 时关闭当前打开的导航下拉面板。
 *
 * @param event 原生键盘事件
 */
function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && openMenuId.value) {
    closeAllMenus()
  }
}

watch(
  () => route.fullPath,
  () => {
    closeAllMenus()
  },
)

onMounted(() => {
  document.addEventListener('click', handleDocumentClick)
  document.addEventListener('keydown', handleKeydown)
  if (!siteStore.loaded) {
    void siteStore.fetchSiteInfo()
  }
  if (authStore.isAuthenticated && !siteStore.topSectionsLoaded && !isNotesActive.value) {
    void siteStore.fetchTopSections()
  }
})

onBeforeUnmount(() => {
  clearHoverCloseTimer()
  document.removeEventListener('click', handleDocumentClick)
  document.removeEventListener('keydown', handleKeydown)
})
</script>

<template>
  <header class="zg-glass-header sticky top-0 z-40">
    <div
      class="flex h-full w-full items-center justify-between gap-3 px-4 sm:px-6 lg:gap-4 lg:px-7 xl:px-8"
    >
      <!-- 左侧区域：移动端目录开关 + Logo/站点名（平板端附带紧凑导航，桌面端等权重占位） -->
      <div class="flex shrink-0 items-center gap-2 sm:gap-3 lg:flex-1 lg:shrink">
        <div class="flex shrink-0 items-center gap-2">
          <button
            v-if="showSidebarToggle"
            type="button"
            class="header-mobile-toggle"
            aria-label="打开目录"
            @click="emit('toggle-sidebar')"
          >
            <Menu :size="17" :stroke-width="1.85" />
          </button>

          <RouterLink
            to="/"
            class="inline-flex cursor-pointer items-center rounded-md py-1 transition-opacity hover:opacity-85"
            aria-label="返回首页"
            title="返回首页"
            @click="handleLogoClick"
          >
            <BrandMark :size="24" :label="siteStore.site.title" show-label />
          </RouterLink>
        </div>

        <!-- 窄屏（< lg）紧凑导航：首页 + 专题下拉（内含全部专题与外链） -->
        <nav
          ref="compactMenuRef"
          class="hidden flex-nowrap items-center gap-1 sm:flex lg:hidden"
          aria-label="主导航"
        >
          <RouterLink
            to="/"
            class="header-nav-link"
            :class="{ 'is-active': isHomeActive }"
          >
            首页
          </RouterLink>

          <div
            v-if="topSections.length > 0 || safeNavLinks.length > 0"
            class="relative"
          >
            <button
              type="button"
              class="header-nav-link header-more-btn"
              :class="{ 'is-open': openMenuId === 'compact', 'has-active': hasActiveSection }"
              :aria-expanded="openMenuId === 'compact'"
              aria-haspopup="menu"
              @click="toggleMenu('compact')"
            >
              <span>专题</span>
              <ChevronDown
                :size="13.5"
                :stroke-width="2"
                class="header-caret-icon"
                :class="{ 'is-open': openMenuId === 'compact' }"
              />
            </button>

            <Transition name="header-pop">
              <div
                v-if="openMenuId === 'compact'"
                class="header-dropdown-panel is-one-col is-align-left"
                role="menu"
                aria-label="专题导航"
              >
                <template v-if="topSections.length > 0">
                  <div class="header-dropdown-head">
                    <span class="text-[11.5px] font-semibold text-ink-faint">专题目录</span>
                    <span class="header-count-pill">{{ topSections.length }}</span>
                  </div>
                  <ul class="header-more-list">
                    <li v-for="section in topSections" :key="section.id">
                      <button
                        type="button"
                        class="header-sub-item"
                        :style="getHueStyle(section.title)"
                        :class="{ 'is-active': siteStore.activeSectionId === section.id }"
                        role="menuitem"
                        @click="navigateSection(section)"
                      >
                        <span class="header-section-dot" aria-hidden="true" />
                        <span class="min-w-0 flex-1 truncate text-left">{{ section.title }}</span>
                        <span class="header-count-pill is-subtle">{{ section.docCount }}</span>
                        <Check
                          v-if="siteStore.activeSectionId === section.id"
                          :size="13"
                          :stroke-width="2.2"
                          class="header-active-check shrink-0"
                        />
                      </button>
                    </li>
                  </ul>
                </template>

                <template v-if="safeNavLinks.length > 0">
                  <div
                    v-if="topSections.length > 0"
                    class="my-1.5 border-t border-line-subtle"
                  />
                  <div class="px-2.5 pb-1 pt-0.5 text-[11px] font-semibold text-ink-faint">
                    常用外链
                  </div>
                  <a
                    v-for="link in safeNavLinks"
                    :key="`compact-${link.title}-${link.url}`"
                    :href="link.url"
                    target="_blank"
                    rel="noopener noreferrer"
                    class="header-sub-item"
                    role="menuitem"
                    @click="closeAllMenus"
                  >
                    <ExternalLink :size="13" :stroke-width="1.85" class="header-sub-icon" />
                    <span class="min-w-0 flex-1 truncate text-left">{{ link.title }}</span>
                  </a>
                </template>
              </div>
            </Transition>
          </div>
        </nav>
      </div>

      <!-- 中间区域：桌面端（lg+）居中主导航（不设 overflow-hidden，防止下拉浮层被裁剪） -->
      <nav
        ref="navRootRef"
        class="hidden shrink-0 flex-nowrap items-center justify-center gap-0.5 lg:flex"
        aria-label="主导航"
      >
        <RouterLink
          to="/"
          class="header-nav-link shrink-0"
          :class="{ 'is-active': isHomeActive }"
        >
          首页
        </RouterLink>

        <div
          v-for="(section, idx) in visibleSections"
          :key="section.id"
          class="relative shrink-0"
          :style="getHueStyle(section.title)"
          @mouseenter="section.subGroups.length > 0 ? handleHoverEnter(section.id) : undefined"
          @mouseleave="section.subGroups.length > 0 ? handleHoverLeave(section.id) : undefined"
        >
          <!-- 有二级子目录的专题：标题直达首篇 + 箭头开关下拉 -->
          <div
            v-if="section.subGroups.length > 0"
            class="header-section-pill"
            :class="{
              'is-open': openMenuId === section.id,
              'has-active': siteStore.activeSectionId === section.id,
            }"
          >
            <RouterLink
              :to="getSectionTarget(section)"
              class="header-section-pill-link"
              @click="closeAllMenus"
            >
              <span class="max-w-[116px] truncate">{{ section.title }}</span>
            </RouterLink>
            <button
              type="button"
              class="header-section-pill-caret"
              :aria-label="`展开 ${section.title} 子目录`"
              :aria-expanded="openMenuId === section.id"
              aria-haspopup="menu"
              @click="toggleMenu(section.id)"
            >
              <ChevronDown
                :size="13"
                :stroke-width="2"
                class="header-caret-icon"
                :class="{ 'is-open': openMenuId === section.id }"
              />
            </button>
          </div>

          <!-- 无二级子目录的一级专题：直接作为导航链接 -->
          <RouterLink
            v-else
            :to="getSectionTarget(section)"
            class="header-nav-link"
            :class="{ 'is-active': siteStore.activeSectionId === section.id }"
            @click="closeAllMenus"
          >
            <span class="max-w-[116px] truncate">{{ section.title }}</span>
          </RouterLink>

          <!-- 悬浮 / 点击二级子目录面板 -->
          <Transition name="header-pop">
            <div
              v-if="section.subGroups.length > 0 && openMenuId === section.id"
              class="header-dropdown-panel"
              :class="[
                section.subGroups.length >= 6 ? 'is-two-col' : 'is-one-col',
                shouldAlignRight(idx, section.subGroups.length) ? 'is-align-right' : 'is-align-left',
              ]"
              role="menu"
              :aria-label="`${section.title} 子目录`"
            >
              <div class="header-dropdown-head">
                <div class="flex min-w-0 items-center gap-2">
                  <span class="header-section-dot" aria-hidden="true" />
                  <span class="truncate text-[12px] font-semibold text-ink-primary">
                    {{ section.title }}
                  </span>
                  <span class="header-count-pill">{{ section.docCount }} 篇</span>
                </div>
                <button
                  type="button"
                  class="header-dropdown-all-btn"
                  @click="navigateSection(section)"
                >
                  全部
                  <ArrowRight :size="11.5" />
                </button>
              </div>

              <div
                class="header-sub-grid"
                :class="section.subGroups.length >= 6 ? 'grid-cols-2' : 'grid-cols-1'"
              >
                <button
                  v-for="sub in section.subGroups"
                  :key="sub.id"
                  type="button"
                  class="header-sub-item"
                  role="menuitem"
                  @click="navigateSubGroup(section, sub)"
                >
                  <Folder :size="13.5" :stroke-width="1.85" class="header-sub-icon" />
                  <span class="min-w-0 flex-1 truncate text-left">{{ sub.title }}</span>
                  <span class="header-count-pill is-subtle">{{ sub.docCount }}</span>
                </button>
              </div>
            </div>
          </Transition>
        </div>

        <!-- 超出 6 个的一级专题收进「更多 ▾」 -->
        <div
          v-if="overflowSections.length > 0"
          class="relative shrink-0"
          @mouseenter="handleHoverEnter('more')"
          @mouseleave="handleHoverLeave('more')"
        >
          <button
            type="button"
            class="header-nav-link header-more-btn"
            :style="activeOverflowSectionStyle"
            :class="{
              'is-open': openMenuId === 'more',
              'has-active': hasOverflowSectionActive,
            }"
            :aria-expanded="openMenuId === 'more'"
            aria-haspopup="menu"
            @click="toggleMenu('more')"
          >
            <span>更多</span>
            <ChevronDown
              :size="13"
              :stroke-width="2"
              class="header-caret-icon"
              :class="{ 'is-open': openMenuId === 'more' }"
            />
          </button>

          <Transition name="header-pop">
            <div
              v-if="openMenuId === 'more'"
              class="header-dropdown-panel is-one-col is-align-right"
              role="menu"
              aria-label="更多专题"
            >
              <div class="header-dropdown-head">
                <span class="text-[11.5px] font-semibold text-ink-faint">更多专题</span>
                <span class="header-count-pill">{{ overflowSections.length }}</span>
              </div>

              <ul class="header-more-list">
                <li v-for="section in overflowSections" :key="section.id">
                  <button
                    type="button"
                    class="header-more-item"
                    :style="getHueStyle(section.title)"
                    :class="{ 'is-active': siteStore.activeSectionId === section.id }"
                    role="menuitem"
                    @click="navigateSection(section)"
                  >
                    <span class="header-section-dot mt-[5px]" aria-hidden="true" />
                    <span class="min-w-0 flex-1 text-left">
                      <span class="flex items-center justify-between gap-2">
                        <span class="truncate text-[13px] font-medium">{{ section.title }}</span>
                        <span class="header-count-pill is-subtle">{{ section.docCount }}</span>
                      </span>
                      <span
                        v-if="getSubPreview(section)"
                        class="mt-0.5 block truncate text-[11px] text-ink-faint"
                      >
                        {{ getSubPreview(section) }}
                      </span>
                    </span>
                  </button>
                </li>
              </ul>
            </div>
          </Transition>
        </div>

        <!-- 自定义外链分隔线 + 外链列表 -->
        <span
          v-if="safeNavLinks.length > 0"
          class="mx-1.5 h-3.5 w-px shrink-0 bg-line"
          aria-hidden="true"
        />

        <a
          v-for="link in safeNavLinks"
          :key="`${link.title}-${link.url}`"
          :href="link.url"
          target="_blank"
          rel="noopener noreferrer"
          class="header-nav-link header-ext-link shrink-0"
          :title="link.url"
        >
          <span class="max-w-[104px] truncate">{{ link.title }}</span>
          <ExternalLink :size="11.5" :stroke-width="1.9" class="shrink-0 opacity-60" />
        </a>
      </nav>

      <!-- 右侧区域：Ctrl+K 搜索 + AI 助手入口 + 主题切换 + 账户头像 -->
      <div class="flex shrink-0 items-center justify-end gap-2 lg:flex-1 lg:shrink">
        <button
          type="button"
          class="header-search-btn"
          aria-label="搜索笔记"
          @click="emit('open-search')"
        >
          <Search :size="14" :stroke-width="1.9" class="text-ink-faint shrink-0" />
          <span class="hidden sm:inline">搜索笔记…</span>
          <kbd class="header-kbd hidden xl:inline-flex">Ctrl K</kbd>
        </button>

        <button
          v-if="showHeaderAiToggle"
          type="button"
          class="header-ai-btn"
          :class="{ 'is-active': aiStore.drawerOpen }"
          :title="aiStore.drawerOpen ? '收起知阁 AI 分栏 (Ctrl+I)' : '打开知阁 AI 并排分栏 (Ctrl+I)'"
          :aria-label="aiStore.drawerOpen ? '收起知阁 AI 分栏' : '打开知阁 AI 并排分栏'"
          :aria-pressed="aiStore.drawerOpen"
          @click="aiStore.toggleDrawer()"
        >
          <PanelRight v-if="aiStore.isDockedOpen" :size="14" :stroke-width="1.95" class="shrink-0" />
          <Sparkles v-else :size="14" :stroke-width="1.9" class="shrink-0" />
          <span class="hidden sm:inline">AI</span>
          <kbd class="header-kbd hidden 2xl:inline-flex">Ctrl I</kbd>
        </button>

        <ThemeToggle />

        <AccountMenu />
      </div>
    </div>
  </header>
</template>

<style scoped>
.header-nav-link {
  display: inline-flex;
  align-items: center;
  height: 34px;
  padding: 0 11px;
  border: 0;
  border-radius: 8px;
  background-color: transparent;
  font-size: 13.5px;
  font-weight: 500;
  line-height: 1;
  color: var(--zg-text-secondary);
  white-space: nowrap;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.header-nav-link:hover {
  color: var(--zg-text-primary);
  background-color: var(--zg-bg-hover);
}

.header-nav-link.is-active,
.header-nav-link.has-active {
  color: var(--zg-item-text, var(--zg-accent-text));
  font-weight: 600;
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
}

.header-nav-link.is-active:hover,
.header-nav-link.has-active:hover,
.header-nav-link.has-active.is-open {
  color: var(--zg-item-text, var(--zg-accent-text));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
}

.header-section-pill {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 34px;
  border: 0;
  border-radius: 8px;
  background-color: transparent;
  font-size: 13.5px;
  font-weight: 500;
  line-height: 1;
  color: var(--zg-text-secondary);
  white-space: nowrap;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.header-section-pill:hover,
.header-section-pill.is-open {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.header-section-pill.has-active {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-weight: 600;
}

.header-section-pill.has-active:hover,
.header-section-pill.has-active.is-open {
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.header-section-pill-link {
  display: inline-flex;
  align-items: center;
  height: 100%;
  padding: 0 2px 0 11px;
  font-size: inherit;
  font-weight: inherit;
  line-height: 1;
  color: inherit;
  border-radius: 8px 0 0 8px;
}

.header-section-pill-caret {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  padding: 0 8px 0 3px;
  border: 0;
  border-radius: 0 8px 8px 0;
  background: transparent;
  color: inherit;
  cursor: pointer;
}

.header-more-btn {
  gap: 3px;
  cursor: pointer;
}

.header-more-btn.is-open {
  color: var(--zg-text-primary);
  background-color: var(--zg-bg-hover);
}

.header-ext-link {
  gap: 4px;
}

.header-nav-link:focus-visible,
.header-section-pill-link:focus-visible,
.header-section-pill-caret:focus-visible,
.header-mobile-toggle:focus-visible,
.header-search-btn:focus-visible {
  outline: 2px solid var(--zg-accent-border);
  outline-offset: 1px;
}

.header-caret-icon {
  flex-shrink: 0;
  opacity: 0.72;
  transition: transform 160ms var(--zg-ease), opacity 140ms var(--zg-ease);
}

.header-caret-icon.is-open {
  transform: rotate(180deg);
  opacity: 1;
}

.header-dropdown-panel {
  position: absolute;
  top: calc(100% + 10px);
  z-index: 60;
  padding: 8px;
  border-radius: 14px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-popover), var(--zg-specular-top);
}

/* 悬浮热区桥接，避免鼠标移向面板时触发闪烁关闭 */
.header-dropdown-panel::before {
  content: "";
  position: absolute;
  top: -12px;
  left: 0;
  right: 0;
  height: 12px;
}

.header-dropdown-panel.is-align-left {
  left: 0;
}

.header-dropdown-panel.is-align-right {
  right: 0;
}

.header-dropdown-panel.is-one-col {
  width: min(256px, calc(100vw - 24px));
}

.header-dropdown-panel.is-two-col {
  width: min(448px, calc(100vw - 24px));
}

.header-dropdown-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 8px 7px;
  margin-bottom: 4px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.header-dropdown-all-btn {
  display: inline-flex;
  align-items: center;
  gap: 2.5px;
  border: 0;
  background: transparent;
  padding: 2px 4px;
  border-radius: 5px;
  font-size: 11.5px;
  font-weight: 550;
  color: var(--zg-item-text, var(--zg-accent-text));
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 120ms var(--zg-ease);
}

.header-dropdown-all-btn:hover {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
}

.header-section-dot {
  width: 6.5px;
  height: 6.5px;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  flex-shrink: 0;
  opacity: 0.88;
}

.header-active-check {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.header-sub-grid {
  display: grid;
  gap: 2px;
  max-height: min(62vh, 380px);
  overflow-y: auto;
}

.header-more-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: min(62vh, 380px);
  overflow-y: auto;
}

.header-sub-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7.5px 9px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease), color 130ms var(--zg-ease);
}

.header-sub-item:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.header-sub-item.is-active {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-weight: 590;
}

.header-more-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 8px 9px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease), color 130ms var(--zg-ease);
}

.header-more-item:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.header-more-item.is-active {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.header-sub-icon {
  flex-shrink: 0;
  color: var(--zg-text-faint);
}

.header-sub-item:hover .header-sub-icon,
.header-more-item:hover .header-sub-icon {
  color: var(--zg-item-solid, var(--zg-accent-text));
}

.header-sub-item.is-active .header-sub-icon,
.header-more-item.is-active .header-sub-icon {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.header-count-pill {
  flex-shrink: 0;
  padding: 0 6.5px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  line-height: 1.55;
}

.header-count-pill.is-subtle {
  color: var(--zg-text-faint);
}

.header-pop-enter-active,
.header-pop-leave-active {
  transition: opacity 130ms var(--zg-ease), transform 130ms var(--zg-ease);
}

.header-pop-enter-from,
.header-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(0.985);
}

.header-mobile-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease);
}

.header-mobile-toggle:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

@media (min-width: 1024px) {
  .header-mobile-toggle {
    display: none;
  }
}

.header-search-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 34px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  font-size: 12.5px;
  white-space: nowrap;
  cursor: pointer;
  box-shadow: var(--zg-specular-top);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

@media (min-width: 640px) {
  .header-search-btn {
    padding: 0 10px 0 11px;
    min-width: 138px;
    justify-content: flex-start;
  }
}

@media (min-width: 1280px) {
  .header-search-btn {
    padding: 0 7px 0 11px;
    min-width: 184px;
    justify-content: space-between;
  }
}

.header-search-btn:hover {
  border-color: var(--zg-border-strong);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transform: translateY(-0.5px);
}

.header-ai-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 540;
  white-space: nowrap;
  cursor: pointer;
  box-shadow: var(--zg-specular-top);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.header-ai-btn:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transform: translateY(-0.5px);
}

.header-ai-btn.is-active {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.header-ai-btn:focus-visible {
  outline: 2px solid var(--zg-accent-border);
  outline-offset: 1px;
}

.header-kbd {
  align-items: center;
  height: 20px;
  padding: 0 5.5px;
  border-radius: 5px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  font-weight: 500;
  color: var(--zg-text-faint);
  line-height: 1;
}
</style>
