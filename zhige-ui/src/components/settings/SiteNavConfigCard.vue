<script setup lang="ts">
/**
 * 后台管理「顶栏导航配置」卡片组件。
 * 支持可视化预览门户顶栏、自定义一级专题的显示增减与拖拽/按钮排序、一键恢复默认自动跟随目录树，
 * 以及顶栏自定义外链的增删与上下排序。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { NButton, NInput } from 'naive-ui'
import {
  ArrowDown,
  ArrowUp,
  ChevronDown,
  Compass,
  ExternalLink,
  GripVertical,
  Link2,
  Plus,
  RotateCcw,
  Trash2,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { useSiteStore } from '@/stores/site'
import type { SiteNavLink } from '@/types/site'
import type { TopSectionItem } from '@/utils/docTree'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'
import { isSafeExternalUrl } from '@/utils/format'
import { getHueStyle } from '@/utils/palette'

const MAX_VISIBLE_SECTIONS = 6
const MAX_NAV_LINKS = 6
const MAX_NAV_SECTIONS = 24

const siteStore = useSiteStore()

const loadingTree = ref(false)
const saving = ref(false)

/** 是否处于自定义专题模式（false 时自动跟随目录树全部一级专题顺序） */
const useCustomSections = ref(false)
/** 当前已选中的顶栏专题 ID 顺序列表 */
const selectedSectionIds = ref<string[]>([])
/** 顶栏自定义外链编辑列表 */
const navLinks = ref<SiteNavLink[]>([])
const navLinkErrors = ref<string[]>([])

/** 拖拽排序中的源下标与悬停目标下标 */
const draggingIndex = ref<number | null>(null)
const dragOverIndex = ref<number | null>(null)

const allSections = computed<TopSectionItem[]>(() => siteStore.topSections)
const sectionById = computed(() => new Map(allSections.value.map((sec) => [sec.id, sec])))

/** 当前在顶栏生效展示的专题列表（按选定顺序或默认目录顺序） */
const activeSections = computed<TopSectionItem[]>(() => {
  if (!useCustomSections.value) {
    return allSections.value
  }
  const ordered: TopSectionItem[] = []
  for (const id of selectedSectionIds.value) {
    const matched = sectionById.value.get(id)
    if (matched) ordered.push(matched)
  }
  return ordered
})

/** 未展示在顶栏的一级专题候选池（点击即可添加） */
const hiddenSections = computed<TopSectionItem[]>(() => {
  if (!useCustomSections.value) return []
  const selectedSet = new Set(selectedSectionIds.value)
  return allSections.value.filter((sec) => !selectedSet.has(sec.id))
})

/** 预览条中直接平铺的专题（前 6 个） */
const previewVisibleSections = computed(() =>
  activeSections.value.slice(0, MAX_VISIBLE_SECTIONS),
)
/** 预览条中收进「更多」的溢出专题 */
const previewOverflowSections = computed(() =>
  activeSections.value.slice(MAX_VISIBLE_SECTIONS),
)
/** 预览条中有效的自定义外链 */
const previewValidLinks = computed(() =>
  navLinks.value.filter((link) => link.title.trim().length > 0 && isSafeExternalUrl(link.url)),
)

/** 从 Store 同步最新站点导航配置到本地表单草稿。 */
function syncFromStore(): void {
  const storedIds = siteStore.site.navSectionIds
  if (storedIds === null) {
    useCustomSections.value = false
    selectedSectionIds.value = allSections.value.map((sec) => sec.id)
  } else {
    useCustomSections.value = true
    const validSet = new Set(allSections.value.map((sec) => sec.id))
    selectedSectionIds.value = storedIds.filter((id) => validSet.has(id))
  }
  navLinks.value = siteStore.site.navLinks.map((item) => ({
    title: item.title,
    url: item.url,
  }))
  navLinkErrors.value = navLinks.value.map(() => '')
}

/** 若当前仍为默认跟随模式，首次调整排序或增减时自动切入自定义模式并初始化有序列表。 */
function ensureCustomMode(): void {
  if (!useCustomSections.value) {
    useCustomSections.value = true
    selectedSectionIds.value = allSections.value.map((sec) => sec.id)
  }
}

/**
 * 将指定索引位置的专题向上或向下移动一位。
 *
 * @param index 当前专题在已选列表中的索引
 * @param delta 移动偏移量（-1 上移，+1 下移）
 */
function moveSection(index: number, delta: -1 | 1): void {
  ensureCustomMode()
  const target = index + delta
  if (target < 0 || target >= selectedSectionIds.value.length) return
  const next = [...selectedSectionIds.value]
  const [moved] = next.splice(index, 1)
  if (!moved) return
  next.splice(target, 0, moved)
  selectedSectionIds.value = next
}

/**
 * 将指定专题移出顶栏导航（不会删除专题或文章）。
 *
 * @param sectionId 待移出的专题节点 ID
 */
function removeSection(sectionId: string): void {
  ensureCustomMode()
  selectedSectionIds.value = selectedSectionIds.value.filter((id) => id !== sectionId)
}

/**
 * 将未展示的专题添加至顶栏导航末尾。
 *
 * @param sectionId 待添加的专题节点 ID
 */
function addSection(sectionId: string): void {
  ensureCustomMode()
  if (selectedSectionIds.value.includes(sectionId)) return
  if (selectedSectionIds.value.length >= MAX_NAV_SECTIONS) {
    toastWarning(`顶栏自定义专题最多支持 ${MAX_NAV_SECTIONS} 个`)
    return
  }
  selectedSectionIds.value = [...selectedSectionIds.value, sectionId]
}

/** 将所有未展示的专题一次性追加至顶栏导航列表。 */
function addAllHiddenSections(): void {
  ensureCustomMode()
  const remaining = hiddenSections.value.map((sec) => sec.id)
  const merged = [...selectedSectionIds.value, ...remaining].slice(0, MAX_NAV_SECTIONS)
  selectedSectionIds.value = merged
}

/** 恢复为默认自动跟随目录树顺序（展示全部一级专题）。 */
function resetToAutoSections(): void {
  useCustomSections.value = false
  selectedSectionIds.value = allSections.value.map((sec) => sec.id)
}

/**
 * 记录开始拖拽的专题行索引。
 *
 * @param index 拖拽源索引
 * @param event 原生拖拽事件
 */
function handleDragStart(index: number, event: DragEvent): void {
  ensureCustomMode()
  draggingIndex.value = index
  dragOverIndex.value = index
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', String(index))
  }
}

/**
 * 处理拖拽悬停目标专题行，更新高亮落点。
 *
 * @param index 悬停目标索引
 * @param event 原生 dragover 事件
 */
function handleDragOver(index: number, event: DragEvent): void {
  if (draggingIndex.value === null) return
  event.preventDefault()
  dragOverIndex.value = index
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move'
  }
}

/**
 * 在目标专题行释放拖拽并重排已选列表顺序。
 *
 * @param targetIndex 放置目标索引
 * @param event 原生 drop 事件
 */
function handleDrop(targetIndex: number, event: DragEvent): void {
  event.preventDefault()
  const sourceIndex = draggingIndex.value
  draggingIndex.value = null
  dragOverIndex.value = null
  if (sourceIndex === null || sourceIndex === targetIndex) return
  const next = [...selectedSectionIds.value]
  const [moved] = next.splice(sourceIndex, 1)
  if (!moved) return
  next.splice(targetIndex, 0, moved)
  selectedSectionIds.value = next
}

/** 拖拽结束时重置拖拽高亮状态。 */
function handleDragEnd(): void {
  draggingIndex.value = null
  dragOverIndex.value = null
}

// ---------- 顶栏自定义外链管理 ----------
/** 新增一条空白的顶栏自定义外链行。 */
function addNavLink(): void {
  if (navLinks.value.length >= MAX_NAV_LINKS) return
  navLinks.value.push({ title: '', url: '' })
  navLinkErrors.value.push('')
}

/**
 * 调整指定顶栏外链行的展示顺序。
 *
 * @param index 当前外链索引
 * @param delta 移动方向（-1 上移，+1 下移）
 */
function moveNavLink(index: number, delta: -1 | 1): void {
  const target = index + delta
  if (target < 0 || target >= navLinks.value.length) return
  const nextLinks = [...navLinks.value]
  const nextErrors = [...navLinkErrors.value]
  const [movedLink] = nextLinks.splice(index, 1)
  const [movedErr] = nextErrors.splice(index, 1)
  if (!movedLink) return
  nextLinks.splice(target, 0, movedLink)
  nextErrors.splice(target, 0, movedErr ?? '')
  navLinks.value = nextLinks
  navLinkErrors.value = nextErrors
}

/**
 * 移除指定索引位置的顶栏自定义外链行。
 *
 * @param index 待删除外链索引
 */
function removeNavLink(index: number): void {
  navLinks.value.splice(index, 1)
  navLinkErrors.value.splice(index, 1)
}

/**
 * 清除指定外链行的校验错误提示。
 *
 * @param index 目标外链索引
 */
function clearNavLinkError(index: number): void {
  if (navLinkErrors.value[index]) {
    navLinkErrors.value[index] = ''
  }
}

/**
 * 校验输入地址是否为合法的 http 或 https URL。
 *
 * @param raw 原始 URL 字符串
 * @returns 协议与格式合法时返回 true
 */
function isValidHttpUrl(raw: string): boolean {
  if (!isSafeExternalUrl(raw)) return false
  try {
    const parsed = new URL(raw.trim())
    return parsed.protocol === 'http:' || parsed.protocol === 'https:'
  } catch {
    return false
  }
}

/**
 * 校验并清洗全部顶栏外链，存在错误时填充行级错误提示。
 *
 * @returns 校验通过时返回清洗后的外链列表，否则返回 null
 */
function validateNavLinks(): SiteNavLink[] | null {
  const errors: string[] = []
  const cleaned: SiteNavLink[] = []
  let hasError = false

  for (const link of navLinks.value) {
    const title = link.title.trim()
    const url = link.url.trim()
    if (!title) {
      errors.push('请输入外链名称')
      hasError = true
    } else if (title.length > 24) {
      errors.push('外链名称最多 24 个字符')
      hasError = true
    } else if (!url || !isValidHttpUrl(url)) {
      errors.push('请输入有效的 http:// 或 https:// 地址')
      hasError = true
    } else {
      errors.push('')
      cleaned.push({ title, url })
    }
  }

  navLinkErrors.value = errors
  return hasError ? null : cleaned
}

/**
 * 校验并保存顶栏专题顺序、增减配置与自定义外链至后端。
 *
 * @returns 异步保存完成后的 Promise
 */
async function handleSaveNavConfig(): Promise<void> {
  const cleanedLinks = validateNavLinks()
  if (!cleanedLinks) {
    toastWarning('请先修正顶栏外链中的错误项')
    return
  }

  saving.value = true
  try {
    await siteStore.saveSettings({
      title: siteStore.site.title,
      tagline: siteStore.site.tagline,
      uploadMaxImageMb: siteStore.site.uploadMaxImageMb || 10,
      navLinks: cleanedLinks,
      useCustomNavSections: useCustomSections.value,
      ...(useCustomSections.value ? { navSectionIds: selectedSectionIds.value } : {}),
    })
    syncFromStore()
    toastSuccess('顶栏导航配置已保存，门户顶栏已实时生效')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存顶栏导航配置失败')
  } finally {
    saving.value = false
  }
}

watch(
  () => [siteStore.site.navSectionIds, siteStore.site.navLinks, siteStore.topSections],
  () => {
    if (!saving.value) {
      syncFromStore()
    }
  },
)

onMounted(async () => {
  loadingTree.value = true
  try {
    await Promise.all([siteStore.fetchSiteInfo(true), siteStore.fetchTopSections(true)])
    syncFromStore()
  } finally {
    loadingTree.value = false
  }
})
</script>

<template>
  <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
    <!-- 卡片标题 -->
    <div class="mb-5 flex flex-wrap items-start justify-between gap-3 border-b border-line-subtle pb-4">
      <div class="flex items-center gap-2.5">
        <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-accent-soft text-accent-text">
          <Compass :size="16" />
        </span>
        <div>
          <h2 class="text-[15.5px] font-semibold text-ink-primary">顶栏导航配置</h2>
          <p class="text-[12.5px] text-ink-muted">
            自由调整门户顶部导航条的专题显示、排列顺序与自定义外链（前 {{ MAX_VISIBLE_SECTIONS }} 个直显，超出自动收入「更多」）
          </p>
        </div>
      </div>

      <span
        class="inline-flex items-center rounded-full px-2.5 py-0.5 text-[11px] font-medium"
        :class="
          useCustomSections
            ? 'border border-accent-border bg-accent-soft text-accent-text'
            : 'bg-muted text-ink-muted'
        "
      >
        {{ useCustomSections ? '自定义排序与显示' : '默认跟随全部目录' }}
      </span>
    </div>

    <!-- 实时预览条 -->
    <div class="mb-5 rounded-control border border-line bg-subtle/75 px-3.5 py-3">
      <div class="mb-2 flex items-center justify-between text-[11px] text-ink-faint">
        <span class="font-medium">门户顶栏实时预览</span>
        <span>共展示 {{ activeSections.length }} 个专题 · {{ previewValidLinks.length }} 个外链</span>
      </div>
      <div class="flex flex-wrap items-center gap-1.5">
        <span class="nav-preview-pill is-home">首页</span>
        <span
          v-for="sec in previewVisibleSections"
          :key="`prev-${sec.id}`"
          class="nav-preview-pill"
          :style="getHueStyle(sec.title)"
        >
          <span class="nav-preview-dot" aria-hidden="true" />
          <span class="max-w-[96px] truncate">{{ sec.title }}</span>
          <ChevronDown v-if="sec.subGroups.length > 0" :size="11.5" class="opacity-60" />
        </span>
        <span v-if="previewOverflowSections.length > 0" class="nav-preview-pill is-more">
          <span>更多（{{ previewOverflowSections.length }}）</span>
          <ChevronDown :size="11.5" class="opacity-65" />
        </span>
        <template v-if="previewValidLinks.length > 0">
          <span class="mx-1 h-3.5 w-px bg-line" aria-hidden="true" />
          <span
            v-for="(link, idx) in previewValidLinks"
            :key="`prev-link-${idx}`"
            class="nav-preview-pill is-ext"
          >
            <span class="max-w-[88px] truncate">{{ link.title }}</span>
            <ExternalLink :size="10.5" class="opacity-65" />
          </span>
        </template>
      </div>
    </div>

    <!-- 一级专题显示与排序 -->
    <div class="mb-5 rounded-card border border-line-subtle bg-subtle/45 p-4">
      <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <span class="text-[13px] font-semibold text-ink-primary">顶栏专题顺序</span>
          <span class="font-mono text-[11px] text-ink-faint">
            {{ activeSections.length }}/{{ allSections.length }}
          </span>
        </div>

        <div class="flex items-center gap-1.5">
          <NButton
            v-if="hiddenSections.length > 0"
            size="tiny"
            secondary
            :disabled="saving"
            @click="addAllHiddenSections"
          >
            <template #icon><Plus :size="12" /></template>
            全部加入
          </NButton>
          <NButton
            v-if="useCustomSections"
            size="tiny"
            quaternary
            :disabled="saving"
            @click="resetToAutoSections"
          >
            <template #icon><RotateCcw :size="12" /></template>
            恢复默认
          </NButton>
        </div>
      </div>

      <div v-if="loadingTree && allSections.length === 0" class="space-y-2 py-2">
        <div v-for="n in 3" :key="n" class="h-10 rounded-lg bg-muted animate-pulse" />
      </div>

      <p
        v-else-if="allSections.length === 0"
        class="rounded-md border border-dashed border-line px-3 py-5 text-center text-[12px] text-ink-faint"
      >
        暂无一级专题目录，前往「文档与目录」新建分组或文档后即可在此排序管理
      </p>

      <template v-else>
        <!-- 当前已展示的专题列表 -->
        <div v-if="activeSections.length > 0" class="space-y-1.5">
          <div
            v-for="(sec, idx) in activeSections"
            :key="sec.id"
            class="nav-sec-row"
            :class="{
              'is-dragging': draggingIndex === idx,
              'is-drag-over': dragOverIndex === idx && draggingIndex !== idx,
            }"
            :style="getHueStyle(sec.title)"
            draggable="true"
            @dragstart="handleDragStart(idx, $event)"
            @dragover="handleDragOver(idx, $event)"
            @drop="handleDrop(idx, $event)"
            @dragend="handleDragEnd"
          >
            <span class="nav-drag-handle" title="拖拽调整顺序" aria-hidden="true">
              <GripVertical :size="14" />
            </span>

            <span class="nav-order-num">{{ idx + 1 }}</span>

            <span class="nav-sec-dot" aria-hidden="true" />

            <div class="min-w-0 flex-1">
              <div class="flex items-center gap-2">
                <span class="truncate text-[13px] font-medium text-ink-primary">{{ sec.title }}</span>
                <span
                  v-if="idx >= MAX_VISIBLE_SECTIONS"
                  class="shrink-0 rounded bg-muted px-1.5 py-0.5 text-[10px] font-medium text-ink-faint"
                >
                  收进「更多」
                </span>
              </div>
              <div class="text-[11px] text-ink-faint">
                {{ sec.docCount }} 篇文档
                <template v-if="sec.subGroups.length > 0"> · {{ sec.subGroups.length }} 个子目录</template>
              </div>
            </div>

            <div class="flex shrink-0 items-center gap-1">
              <button
                type="button"
                class="nav-row-btn"
                title="上移"
                aria-label="上移专题"
                :disabled="saving || idx === 0"
                @click="moveSection(idx, -1)"
              >
                <ArrowUp :size="13" />
              </button>
              <button
                type="button"
                class="nav-row-btn"
                title="下移"
                aria-label="下移专题"
                :disabled="saving || idx === activeSections.length - 1"
                @click="moveSection(idx, 1)"
              >
                <ArrowDown :size="13" />
              </button>
              <button
                type="button"
                class="nav-row-btn is-danger"
                title="移出顶栏（不删除原目录与文章）"
                aria-label="移出顶栏"
                :disabled="saving"
                @click="removeSection(sec.id)"
              >
                <X :size="13.5" />
              </button>
            </div>
          </div>
        </div>

        <p
          v-else
          class="rounded-md border border-dashed border-line px-3 py-4 text-center text-[12px] text-ink-faint"
        >
          当前顶栏不展示任何专题（仅保留「首页」），可从下方点击添加专题
        </p>

        <!-- 未展示的专题候选池 -->
        <div
          v-if="hiddenSections.length > 0"
          class="mt-3.5 border-t border-line-subtle pt-3"
        >
          <div class="mb-2 text-[11.5px] font-medium text-ink-muted">
            未在顶栏展示的专题（点击添加到顶栏）
          </div>
          <div class="flex flex-wrap gap-1.5">
            <button
              v-for="sec in hiddenSections"
              :key="`hidden-${sec.id}`"
              type="button"
              class="nav-add-chip"
              :style="getHueStyle(sec.title)"
              :disabled="saving"
              @click="addSection(sec.id)"
            >
              <Plus :size="12" />
              <span>{{ sec.title }}</span>
              <span class="font-mono text-[10.5px] opacity-65">{{ sec.docCount }}</span>
            </button>
          </div>
        </div>

        <p class="mt-3 text-[11.5px] text-ink-faint">
          提示：支持按住左侧手柄拖拽排序或点击上下箭头调整；移出顶栏仅隐藏导航入口，不会删除对应目录或文章。
        </p>
      </template>
    </div>

    <!-- 顶栏自定义外链编辑器（支持增删与排序） -->
    <div class="mb-5 rounded-card border border-line-subtle bg-subtle/45 p-4">
      <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <Link2 :size="14" class="text-ink-muted" />
          <span class="text-[13px] font-semibold text-ink-primary">顶栏自定义外链</span>
          <span class="font-mono text-[11px] text-ink-faint">
            {{ navLinks.length }}/{{ MAX_NAV_LINKS }}
          </span>
        </div>
        <NButton
          size="tiny"
          secondary
          :disabled="saving || navLinks.length >= MAX_NAV_LINKS"
          @click="addNavLink"
        >
          <template #icon><Plus :size="12.5" /></template>
          添加外链
        </NButton>
      </div>

      <div v-if="navLinks.length > 0" class="space-y-2.5">
        <div
          v-for="(link, idx) in navLinks"
          :key="`nav-link-${idx}`"
          class="space-y-1"
        >
          <div class="grid grid-cols-1 items-center gap-2 sm:grid-cols-[164px_minmax(0,1fr)_auto]">
            <NInput
              v-model:value="link.title"
              size="small"
              placeholder="名称，如：在线工具"
              maxlength="24"
              :disabled="saving"
              @update:value="clearNavLinkError(idx)"
            />
            <NInput
              v-model:value="link.url"
              size="small"
              placeholder="https://example.com"
              maxlength="300"
              :disabled="saving"
              @update:value="clearNavLinkError(idx)"
            />
            <div class="flex items-center justify-end gap-1">
              <button
                type="button"
                class="nav-row-btn"
                title="上移"
                aria-label="上移外链"
                :disabled="saving || idx === 0"
                @click="moveNavLink(idx, -1)"
              >
                <ArrowUp :size="13" />
              </button>
              <button
                type="button"
                class="nav-row-btn"
                title="下移"
                aria-label="下移外链"
                :disabled="saving || idx === navLinks.length - 1"
                @click="moveNavLink(idx, 1)"
              >
                <ArrowDown :size="13" />
              </button>
              <button
                type="button"
                class="nav-row-btn is-danger"
                title="删除外链"
                aria-label="删除外链"
                :disabled="saving"
                @click="removeNavLink(idx)"
              >
                <Trash2 :size="13.5" />
              </button>
            </div>
          </div>
          <p
            v-if="navLinkErrors[idx]"
            class="pl-0.5 text-[11.5px] text-[var(--zg-callout-danger-title)]"
          >
            {{ navLinkErrors[idx] }}
          </p>
        </div>
      </div>

      <p
        v-else
        class="rounded-md border border-dashed border-line px-3 py-3 text-center text-[12px] text-ink-faint"
      >
        暂未配置顶栏外链，支持最多 {{ MAX_NAV_LINKS }} 个 http(s):// 链接
      </p>
    </div>

    <div class="flex justify-end">
      <NButton type="primary" :loading="saving" @click="handleSaveNavConfig">
        保存顶栏导航
      </NButton>
    </div>
  </section>
</template>

<style scoped>
.nav-preview-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 9px;
  border-radius: 7px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 500;
}

.nav-preview-pill.is-home {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-weight: 600;
}

.nav-preview-pill.is-more,
.nav-preview-pill.is-ext {
  color: var(--zg-text-muted);
}

.nav-preview-dot,
.nav-sec-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  flex-shrink: 0;
  background-color: var(--zg-item-solid, var(--zg-accent));
}

.nav-sec-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 10px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    opacity 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.nav-sec-row:hover {
  border-color: var(--zg-border-strong);
}

.nav-sec-row.is-dragging {
  opacity: 0.45;
}

.nav-sec-row.is-drag-over {
  border-color: var(--zg-accent);
  box-shadow: 0 0 0 2px var(--zg-accent-soft);
}

.nav-drag-handle {
  display: inline-flex;
  align-items: center;
  color: var(--zg-text-faint);
  cursor: grab;
  flex-shrink: 0;
}

.nav-drag-handle:active {
  cursor: grabbing;
}

.nav-order-num {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-family: var(--zg-font-mono);
  font-size: 11px;
  font-weight: 600;
  flex-shrink: 0;
}

.nav-row-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  transition:
    background-color 120ms var(--zg-ease),
    border-color 120ms var(--zg-ease),
    color 120ms var(--zg-ease);
}

.nav-row-btn:hover:not(:disabled) {
  border-color: var(--zg-border-default);
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.nav-row-btn.is-danger:hover:not(:disabled) {
  border-color: var(--zg-callout-danger-border);
  background-color: var(--zg-callout-danger-bg);
  color: var(--zg-callout-danger-title);
}

.nav-row-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.nav-add-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px dashed var(--zg-item-border, var(--zg-border-strong));
  background-color: var(--zg-item-bg, var(--zg-bg-elevated));
  color: var(--zg-item-text, var(--zg-text-secondary));
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.nav-add-chip:hover:not(:disabled) {
  border-style: solid;
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft));
  transform: translateY(-1px);
}

.nav-add-chip:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
</style>
