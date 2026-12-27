<script setup lang="ts">
import { computed } from 'vue'
import { ChevronDown, ExternalLink, FileText, Folder } from 'lucide-vue-next'
import type { PublicDocTreeNode } from '@/types/reader'
import { isSafeHttpUrl } from '@/utils/kb'

const props = withDefaults(
  defineProps<{
    node: PublicDocTreeNode
    username: string
    bookSlug: string
    activeDocSlug: string
    expandedIds: Set<string>
    nested?: boolean
  }>(),
  {
    nested: false,
  },
)

const emit = defineEmits<{
  toggle: [nodeId: string]
  navigate: []
}>()

const hasChildren = computed(() => props.node.children.length > 0)
const isExpanded = computed(() => props.expandedIds.has(props.node.id))
const isActiveDoc = computed(
  () =>
    props.node.nodeType === 'DOC' &&
    props.node.readable &&
    props.node.slug === props.activeDocSlug,
)
const safeExternalUrl = computed(() =>
  props.node.nodeType === 'LINK' && isSafeHttpUrl(props.node.externalUrl)
    ? props.node.externalUrl!.trim()
    : null,
)
const docRoute = computed(
  () => `/@${encodeURIComponent(props.username)}/${encodeURIComponent(props.bookSlug)}/${encodeURIComponent(props.node.slug)}`,
)

function handleToggle(): void {
  emit('toggle', props.node.id)
}

function handleDocNavigate(): void {
  emit('navigate')
}
</script>

<template>
  <li class="rsn-item" :class="{ 'is-group-root': node.nodeType === 'GROUP' && !nested }">
    <!-- 分组节点：纯折叠容器 -->
    <button
      v-if="node.nodeType === 'GROUP'"
      type="button"
      class="rsn-row rsn-group-btn"
      :class="{ 'is-nested': nested }"
      :aria-expanded="isExpanded"
      :title="node.title"
      @click="handleToggle"
    >
      <span class="rsn-label-wrap">
        <Folder v-if="nested" :size="13.5" class="rsn-icon is-muted" />
        <span class="rsn-title">{{ node.title }}</span>
      </span>
      <ChevronDown
        v-if="hasChildren"
        :size="13.5"
        class="rsn-chevron"
        :class="{ 'is-collapsed': !isExpanded }"
      />
    </button>

    <!-- 外链节点：新标签页安全跳转 -->
    <a
      v-else-if="node.nodeType === 'LINK' && safeExternalUrl"
      :href="safeExternalUrl"
      target="_blank"
      rel="noopener noreferrer"
      class="rsn-row rsn-link"
      :class="{ 'is-nested': nested }"
      :title="`${node.title}（在新标签页打开）`"
    >
      <span class="rsn-label-wrap">
        <span class="rsn-title">{{ node.title }}</span>
      </span>
      <ExternalLink :size="12" class="rsn-ext-icon" />
    </a>

    <div
      v-else-if="node.nodeType === 'LINK'"
      class="rsn-row rsn-link is-disabled"
      :class="{ 'is-nested': nested }"
      :title="node.title"
    >
      <span class="rsn-label-wrap">
        <span class="rsn-title">{{ node.title }}</span>
      </span>
      <ExternalLink :size="12" class="rsn-ext-icon" />
    </div>

    <!-- 可阅读文档节点（可同时挂载子节点） -->
    <div
      v-else-if="node.readable"
      class="rsn-doc-row"
      :class="{ 'is-active': isActiveDoc, 'is-nested': nested }"
    >
      <RouterLink
        :to="docRoute"
        class="rsn-doc-link"
        :class="{ 'is-active': isActiveDoc }"
        :title="node.title"
        @click="handleDocNavigate"
      >
        <span class="rsn-title">{{ node.title }}</span>
      </RouterLink>
      <button
        v-if="hasChildren"
        type="button"
        class="rsn-toggle-btn"
        :aria-label="isExpanded ? '折叠子文档' : '展开子文档'"
        :aria-expanded="isExpanded"
        @click.stop="handleToggle"
      >
        <ChevronDown
          :size="13.5"
          class="rsn-chevron"
          :class="{ 'is-collapsed': !isExpanded }"
        />
      </button>
    </div>

    <!-- 不可阅读的父文档（仅作为已发布子文档的折叠父级） -->
    <button
      v-else
      type="button"
      class="rsn-row rsn-parent-only"
      :class="{ 'is-nested': nested }"
      :aria-expanded="isExpanded"
      :title="node.title"
      @click="handleToggle"
    >
      <span class="rsn-label-wrap">
        <FileText :size="13" class="rsn-icon is-muted" />
        <span class="rsn-title">{{ node.title }}</span>
      </span>
      <ChevronDown
        v-if="hasChildren"
        :size="13.5"
        class="rsn-chevron"
        :class="{ 'is-collapsed': !isExpanded }"
      />
    </button>

    <!-- 递归子节点（最多 4 级） -->
    <ul v-if="hasChildren && isExpanded" class="rsn-children">
      <ReaderSidebarNode
        v-for="child in node.children"
        :key="child.id"
        :node="child"
        :username="username"
        :book-slug="bookSlug"
        :active-doc-slug="activeDocSlug"
        :expanded-ids="expandedIds"
        nested
        @toggle="emit('toggle', $event)"
        @navigate="emit('navigate')"
      />
    </ul>
  </li>
</template>

<style scoped>
.rsn-item {
  list-style: none;
}

.rsn-item.is-group-root + .rsn-item.is-group-root {
  margin-top: 14px;
}

.rsn-item.is-group-root:not(:first-child) {
  margin-top: 14px;
}

.rsn-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  width: 100%;
  padding: 6px 9px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-secondary);
  font-family: var(--zg-font-sans);
  font-size: 13.5px;
  line-height: 1.42;
  text-align: left;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.rsn-row:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.rsn-group-btn {
  padding: 5px 8px;
  font-size: 12.5px;
  font-weight: 620;
  color: var(--zg-text-primary);
  letter-spacing: 0.005em;
}

.rsn-group-btn.is-nested {
  font-size: 13px;
  font-weight: 560;
  color: var(--zg-text-secondary);
}

.rsn-parent-only {
  font-size: 13px;
  color: var(--zg-text-muted);
}

.rsn-link {
  text-decoration: none;
  color: var(--zg-text-secondary);
}

.rsn-link.is-disabled {
  color: var(--zg-text-faint);
  cursor: default;
}

.rsn-link.is-disabled:hover {
  background: transparent;
  color: var(--zg-text-faint);
}

.rsn-label-wrap {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.rsn-title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rsn-icon.is-muted {
  color: var(--zg-text-faint);
  flex-shrink: 0;
}

.rsn-ext-icon {
  color: var(--zg-text-faint);
  flex-shrink: 0;
  opacity: 0.72;
  transition: color 120ms var(--zg-ease), opacity 120ms var(--zg-ease);
}

.rsn-link:hover .rsn-ext-icon {
  color: var(--zg-accent-text);
  opacity: 1;
}

.rsn-chevron {
  color: var(--zg-text-faint);
  flex-shrink: 0;
  transition: transform 160ms var(--zg-ease), color 120ms var(--zg-ease);
}

.rsn-chevron.is-collapsed {
  transform: rotate(-90deg);
}

.rsn-doc-row {
  position: relative;
  display: flex;
  align-items: center;
  border-radius: 7px;
  transition: background-color 120ms var(--zg-ease);
}

.rsn-doc-row:hover {
  background-color: var(--zg-bg-hover);
}

.rsn-doc-row.is-active {
  background-color: var(--zg-accent-soft);
}

.rsn-doc-row.is-active::before {
  content: "";
  position: absolute;
  left: 0;
  top: 7px;
  bottom: 7px;
  width: 2.5px;
  border-radius: 999px;
  background-color: var(--zg-accent);
}

.rsn-doc-row.is-nested.is-active::before {
  left: -10px;
}

.rsn-doc-link {
  flex: 1;
  min-width: 0;
  display: block;
  padding: 6px 9px;
  font-size: 13.5px;
  line-height: 1.42;
  color: var(--zg-text-secondary);
  text-decoration: none;
  transition: color 120ms var(--zg-ease);
}

.rsn-doc-link:hover {
  color: var(--zg-text-primary);
}

.rsn-doc-link.is-active {
  color: var(--zg-accent-text);
  font-weight: 580;
}

.rsn-toggle-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  margin-right: 3px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.rsn-toggle-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.rsn-children {
  margin: 3px 0 4px 10px;
  padding: 0 0 0 9px;
  border-left: 1px solid var(--zg-border-default);
  display: flex;
  flex-direction: column;
  gap: 2px;
}
</style>
