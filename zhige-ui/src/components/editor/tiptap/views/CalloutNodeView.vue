<script setup lang="ts">
/**
 * 提示信息框（Callout）Vue NodeView 组件。
 * 视觉上 1:1 对齐阅读端 `.zg-callout-v2` 美学，支持原地编辑标题与正文、
 * 点击图标徽章弹出简洁设置面板切换 10 色色板、内置图标或 Emoji、显隐标题及删除块。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { NodeViewContent, NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { Eye, EyeOff, Palette, Trash2 } from 'lucide-vue-next'
import {
  CALLOUT_COLOR_OPTIONS,
  CALLOUT_DEFAULT_LABELS,
  CALLOUT_ICON_NAME_SET,
  CALLOUT_ICON_NAMES,
  CALLOUT_PRESET_COLORS,
  CALLOUT_PRESET_ICONS,
  resolveCalloutAccentCss,
  type CalloutVariant,
} from '../constants'

const props = defineProps(nodeViewProps)

/** 根容器 DOM 引用（用于点击外部自动关闭设置浮层） */
const rootRef = ref<InstanceType<typeof NodeViewWrapper> | null>(null)
/** 配色与图标设置浮层开关 */
const panelOpen = ref(false)

/** 当前语义变体 */
const variant = computed<CalloutVariant>(() => {
  const raw = String(props.node.attrs.variant ?? 'info')
  if (raw === 'tip' || raw === 'info' || raw === 'note' || raw === 'warning' || raw === 'danger') {
    return raw
  }
  return 'custom'
})

/** 当前生效的色板名或十六进制色值 */
const effectiveColor = computed<string>(() => {
  const custom = props.node.attrs.color ? String(props.node.attrs.color).trim() : ''
  if (custom) return custom
  return variant.value !== 'custom' ? CALLOUT_PRESET_COLORS[variant.value] : 'blue'
})

/** 当前生效的 CSS 强调色表达式 */
const accentCss = computed<string>(() => {
  const fallback = variant.value !== 'custom' ? CALLOUT_PRESET_COLORS[variant.value] : 'blue'
  return resolveCalloutAccentCss(props.node.attrs.color ? String(props.node.attrs.color) : null, fallback)
})

/** 当前生效的图标值（内置图标名或 Emoji） */
const effectiveIcon = computed<string>(() => {
  const custom = props.node.attrs.icon ? String(props.node.attrs.icon).trim() : ''
  if (custom) return custom
  return variant.value !== 'custom' ? CALLOUT_PRESET_ICONS[variant.value] : ''
})

/** 判断当前图标是否为内置 CSS 掩码图标 */
const isBuiltinIcon = computed<boolean>(() =>
  CALLOUT_ICON_NAME_SET.has(effectiveIcon.value.toLowerCase()),
)

/** 当前自定义标题 */
const title = computed<string>(() => String(props.node.attrs.title ?? ''))

/** 标题栏默认占位文案 */
const titlePlaceholder = computed<string>(() =>
  variant.value !== 'custom' ? CALLOUT_DEFAULT_LABELS[variant.value] : '输入提示框标题…',
)

/** 是否隐藏标题栏 */
const noTitle = computed<boolean>(() => Boolean(props.node.attrs.noTitle))

/** 自定义 Emoji 输入值绑定 */
const emojiInput = computed<string>({
  get: () => (isBuiltinIcon.value ? '' : effectiveIcon.value),
  set: (val: string) => {
    const trimmed = val.trim()
    props.updateAttributes({
      icon: trimmed || null,
      ...(trimmed && noTitle.value ? { noTitle: false } : {}),
    })
  },
})

/**
 * 切换设置浮层开关。
 */
function togglePanel(): void {
  panelOpen.value = !panelOpen.value
}

/**
 * 选择配色色板。
 *
 * @param colorName 色板名（如 `blue`、`red`）
 */
function selectColor(colorName: string): void {
  props.updateAttributes({ color: colorName })
}

/**
 * 选择内置图标；若当前处于无标题纯背景模式，选定新图标时自动展开标题栏以呈现图标。
 *
 * @param iconName 内置图标白名单名称
 */
function selectIcon(iconName: string): void {
  const current = effectiveIcon.value.toLowerCase()
  if (current === iconName) {
    props.updateAttributes({ icon: '' })
    return
  }
  props.updateAttributes({
    icon: iconName,
    ...(noTitle.value ? { noTitle: false } : {}),
  })
}

/**
 * 更新提示框标题属性。
 *
 * @param event 原生输入事件
 */
function onTitleInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.updateAttributes({ title: target.value })
}

/**
 * 切换标题栏显隐状态。
 */
function toggleNoTitle(): void {
  props.updateAttributes({ noTitle: !noTitle.value })
}

/**
 * 删除当前提示信息框节点。
 */
function removeBlock(): void {
  panelOpen.value = false
  props.deleteNode()
}

/**
 * 监听全局 mousedown，点击组件外部时收起设置浮层。
 *
 * @param event 鼠标按下事件
 */
function handleDocumentMouseDown(event: MouseEvent): void {
  if (!panelOpen.value) return
  const el = rootRef.value?.$el as HTMLElement | undefined
  if (el && event.target instanceof Node && !el.contains(event.target)) {
    panelOpen.value = false
  }
}

onMounted(() => {
  document.addEventListener('mousedown', handleDocumentMouseDown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', handleDocumentMouseDown)
})
</script>

<template>
  <NodeViewWrapper
    ref="rootRef"
    as="div"
    class="zg-callout-v2 zg-ve-callout"
    :class="{
      'zg-callout-v2-notitle': noTitle,
      'is-selected': selected,
      'is-panel-open': panelOpen,
    }"
    :style="{ '--zg-callout-accent': accentCss }"
  >
    <!-- 显式标题栏 -->
    <div
      v-if="!noTitle"
      class="zg-callout-v2-header zg-ve-callout-header"
      contenteditable="false"
      data-node-control="true"
    >
      <button
        type="button"
        class="zg-callout-v2-icon-badge zg-ve-callout-icon-btn"
        :class="{ 'is-emoji': effectiveIcon && !isBuiltinIcon }"
        title="点击切换配色与图标"
        aria-label="切换配色与图标"
        @click="togglePanel"
      >
        <span
          v-if="effectiveIcon && isBuiltinIcon"
          class="zg-callout-v2-icon zg-icon"
          :class="`zg-icon-${effectiveIcon.toLowerCase()}`"
        />
        <span v-else-if="effectiveIcon" class="zg-callout-v2-emoji">
          {{ effectiveIcon }}
        </span>
        <Palette v-else :size="13" />
      </button>

      <input
        type="text"
        class="zg-ve-callout-title-input"
        :value="title"
        :placeholder="titlePlaceholder"
        aria-label="提示框标题"
        @input="onTitleInput"
      />

      <div class="zg-ve-node-actions">
        <button
          type="button"
          class="zg-ve-icon-action"
          title="样式与图标"
          aria-label="样式与图标"
          @click="togglePanel"
        >
          <Palette :size="13" />
        </button>
        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除提示框"
          aria-label="删除提示框"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <!-- 无标题模式下的悬浮快捷控制条 -->
    <div
      v-else
      class="zg-ve-floating-bar"
      contenteditable="false"
      data-node-control="true"
    >
      <button
        type="button"
        class="zg-ve-icon-action"
        title="配色与图标"
        aria-label="配色与图标"
        @click="togglePanel"
      >
        <Palette :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action"
        title="显示标题"
        aria-label="显示标题"
        @click="toggleNoTitle"
      >
        <Eye :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action is-danger"
        title="删除提示框"
        aria-label="删除提示框"
        @click="removeBlock"
      >
        <Trash2 :size="13" />
      </button>
    </div>

    <!-- 配色与图标设置浮层 -->
    <div
      v-if="panelOpen"
      class="zg-ve-callout-popover"
      contenteditable="false"
      data-node-control="true"
    >
      <div class="zg-ve-popover-section">
        <span class="zg-ve-popover-label">主题配色</span>
        <div class="zg-ve-color-grid">
          <button
            v-for="color in CALLOUT_COLOR_OPTIONS"
            :key="color.name"
            type="button"
            class="zg-ve-color-dot"
            :class="{ 'is-active': effectiveColor.toLowerCase() === color.name }"
            :style="{ '--dot-color': `var(--zg-palette-${color.name})` }"
            :title="color.label"
            :aria-label="`切换到${color.label}`"
            @click="selectColor(color.name)"
          />
        </div>
      </div>

      <div class="zg-ve-popover-section">
        <span class="zg-ve-popover-label">内置图标</span>
        <div class="zg-ve-icon-grid">
          <button
            v-for="iconName in CALLOUT_ICON_NAMES"
            :key="iconName"
            type="button"
            class="zg-ve-icon-choice"
            :class="{ 'is-active': effectiveIcon.toLowerCase() === iconName }"
            :title="iconName"
            :aria-label="`使用 ${iconName} 图标`"
            @click="selectIcon(iconName)"
          >
            <span class="zg-icon" :class="`zg-icon-${iconName}`" />
          </button>
        </div>
      </div>

      <div class="zg-ve-popover-section">
        <span class="zg-ve-popover-label">自定义 Emoji</span>
        <input
          v-model="emojiInput"
          type="text"
          class="zg-ve-mini-input"
          placeholder="输入 Emoji，如 🚀"
          maxlength="8"
          aria-label="自定义 Emoji 图标"
        />
      </div>

      <div class="zg-ve-popover-footer">
        <button type="button" class="zg-ve-text-btn" @click="toggleNoTitle">
          <EyeOff v-if="!noTitle" :size="13" />
          <Eye v-else :size="13" />
          <span>{{ noTitle ? '显示标题与图标' : '无标题纯背景' }}</span>
        </button>
        <button type="button" class="zg-ve-text-btn is-danger" @click="removeBlock">
          <Trash2 :size="13" />
          <span>删除块</span>
        </button>
      </div>
    </div>

    <NodeViewContent class="zg-callout-v2-body zg-ve-node-content" />
  </NodeViewWrapper>
</template>
