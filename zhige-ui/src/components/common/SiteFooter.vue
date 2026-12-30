<script setup lang="ts">
/**
 * 全站极简页脚组件。
 * 采用克制的单栏三段式版式：左侧触感「回到顶部」操作、中间站点与作者版权声明、右侧个人站点外链集合，
 * 统一由设计令牌驱动以适配亮色纸感与深邃暗黑双主题。
 */
import { computed } from 'vue'
import { ArrowUp, ArrowUpRight } from 'lucide-vue-next'
import { useSiteStore } from '@/stores/site'

/** 页脚个人站点外链条目定义。 */
interface PersonalSiteLink {
  /** 展示名称 */
  label: string
  /** 完整跳转地址 */
  url: string
  /** 悬浮提示说明 */
  title: string
}

withDefaults(
  defineProps<{
    /** 是否与三栏阅读页同宽（全宽自适应），默认采用首页响应式版心（1280px / 2xl 1440px） */
    fluid?: boolean
  }>(),
  {
    fluid: false,
  },
)

/** 站长个人关联站点外链列表（统一在页脚右侧展示）。 */
const PERSONAL_SITE_LINKS: readonly PersonalSiteLink[] = [
  {
    label: '东东のAI工坊',
    url: 'https://api.eastfond.com/',
    title: '东东のAI工坊 · api.eastfond.com',
  },
  {
    label: '东东の博客',
    url: 'https://blog.eastfond.com/',
    title: '东东の博客 · blog.eastfond.com',
  },
  {
    label: '开发工具',
    url: 'https://jetbra.eastech.edu.kg/',
    title: '开发工具 · jetbra.eastech.edu.kg',
  },
  {
    label: 'SubFuse',
    url: 'https://sf.eastfond.com/',
    title: 'SubFuse · 订阅转换与管理服务',
  },
  {
    label: 'Temp Email',
    url: 'https://mail.eastduan.nyc.mn/',
    title: 'Temp Email · 临时邮箱',
  },
]

const siteStore = useSiteStore()
const currentYear = new Date().getFullYear()

/** 当前站点名称，缺省时回退为默认站名。 */
const siteTitle = computed(() => siteStore.site.title?.trim() || '知阁')

/**
 * 平滑滚动返回当前页面顶部（遵循系统减弱动态效果偏好）。
 */
function scrollToTop(): void {
  const prefersReduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  window.scrollTo({ top: 0, behavior: prefersReduced ? 'auto' : 'smooth' })
}
</script>

<template>
  <footer class="sf-root" :class="{ 'is-fluid': fluid }" role="contentinfo">
    <div class="sf-inner" :class="{ 'is-fluid': fluid }">
      <!-- 左侧：克制触感「回到顶部」控件 -->
      <div class="sf-left">
        <button
          type="button"
          class="sf-top-btn"
          aria-label="回到页面顶部"
          @click="scrollToTop"
        >
          <span class="sf-top-icon" aria-hidden="true">
            <ArrowUp :size="12.5" :stroke-width="2.1" class="sf-top-arrow" />
          </span>
          <span class="sf-top-label">回到顶部</span>
        </button>
      </div>

      <!-- 中间：站点与作者版权声明 -->
      <p class="sf-copyright">
        <span class="sf-copyright-year">© {{ currentYear }}</span>
        <span class="sf-copyright-site">{{ siteTitle }}</span>
        <span class="sf-sep" aria-hidden="true">·</span>
        <span class="sf-copyright-author">East</span>
        <span class="sf-divider" aria-hidden="true" />
        <span class="sf-copyright-rights">版权所有</span>
      </p>

      <!-- 右侧：个人站点外链 -->
      <nav class="sf-links" aria-label="我的网站">
        <a
          v-for="item in PERSONAL_SITE_LINKS"
          :key="item.url"
          :href="item.url"
          :title="item.title"
          target="_blank"
          rel="noopener noreferrer"
          class="sf-site-link"
        >
          <span>{{ item.label }}</span>
          <ArrowUpRight :size="11.5" :stroke-width="2" class="sf-link-arrow" aria-hidden="true" />
        </a>
      </nav>
    </div>
  </footer>
</template>

<style scoped>
.sf-root {
  position: relative;
  margin-top: 24px;
  border-top: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  transition: var(--zg-theme-transition);
}

.sf-root.is-fluid {
  margin-top: 0;
}

/* 顶部发丝分隔线中央微弱品牌高光 */
.sf-root::before {
  content: "";
  position: absolute;
  top: -1px;
  left: 50%;
  width: min(520px, 72%);
  height: 1px;
  transform: translateX(-50%);
  background: linear-gradient(90deg, transparent, var(--zg-accent-border), transparent);
  pointer-events: none;
}

.sf-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px 24px;
  max-width: 1280px;
  margin: 0 auto;
  padding: 16px 24px;
}

@media (min-width: 1536px) {
  .sf-inner:not(.is-fluid) {
    max-width: 1440px;
  }
}

.sf-inner.is-fluid {
  max-width: none;
  padding: 16px 24px;
}

@media (min-width: 1024px) {
  .sf-inner.is-fluid {
    padding: 16px 32px;
  }
}

.sf-left {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
}

.sf-top-btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 28px;
  padding: 0 9px 0 4px;
  margin-left: -4px;
  border: 1px solid transparent;
  border-radius: 999px;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  transition:
    background-color 150ms var(--zg-ease),
    border-color 150ms var(--zg-ease),
    color 150ms var(--zg-ease);
}

.sf-top-btn:hover {
  border-color: var(--zg-border-subtle);
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.sf-top-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: 1px solid var(--zg-border-default);
  border-radius: 999px;
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-muted);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transition:
    background-color 150ms var(--zg-ease),
    border-color 150ms var(--zg-ease),
    color 150ms var(--zg-ease);
}

.sf-top-btn:hover .sf-top-icon {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.sf-top-arrow {
  transition: transform 160ms var(--zg-ease);
}

.sf-top-btn:hover .sf-top-arrow {
  transform: translateY(-1.5px);
}

.sf-top-btn:active .sf-top-arrow {
  transform: translateY(0);
}

.sf-top-label {
  letter-spacing: 0.01em;
}

.sf-copyright {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  gap: 5px;
  height: 28px;
  color: var(--zg-text-faint);
  font-size: 12px;
  line-height: 1;
  white-space: nowrap;
}

.sf-copyright-year {
  color: var(--zg-text-muted);
  font-variant-numeric: tabular-nums;
}

.sf-copyright-site {
  color: var(--zg-text-secondary);
  font-weight: 550;
}

.sf-copyright-author {
  color: var(--zg-text-primary);
  font-weight: 600;
  letter-spacing: 0.01em;
}

.sf-sep {
  opacity: 0.45;
}

.sf-divider {
  width: 1px;
  height: 10px;
  margin: 0 3px;
  background-color: var(--zg-border-strong);
  opacity: 0.7;
}

.sf-copyright-rights {
  color: var(--zg-text-faint);
}

.sf-links {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 2px 8px;
  margin-right: -6px;
  min-width: 0;
}

.sf-site-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 28px;
  padding: 0 6px;
  border-radius: 6px;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 480;
  line-height: 1;
  white-space: nowrap;
  transition:
    color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease);
}

.sf-site-link:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-accent-text);
}

.sf-top-btn:focus-visible,
.sf-site-link:focus-visible {
  outline: 2px solid var(--zg-accent);
  outline-offset: 2px;
}

.sf-link-arrow {
  flex-shrink: 0;
  opacity: 0.42;
  transition: opacity 140ms var(--zg-ease), transform 140ms var(--zg-ease);
}

.sf-site-link:hover .sf-link-arrow {
  opacity: 0.95;
  transform: translate(1px, -1px);
}

@media (max-width: 960px) {
  .sf-inner {
    flex-direction: column;
    justify-content: center;
    gap: 8px;
    padding: 16px 20px;
  }

  .sf-left {
    order: 3;
  }

  .sf-top-btn {
    margin-left: 0;
  }

  .sf-copyright {
    order: 2;
  }

  .sf-links {
    order: 1;
    justify-content: center;
    gap: 2px 6px;
    margin-right: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .sf-root,
  .sf-top-btn,
  .sf-top-icon,
  .sf-top-arrow,
  .sf-site-link,
  .sf-link-arrow {
    transition: none;
  }

  .sf-top-btn:hover .sf-top-arrow,
  .sf-site-link:hover .sf-link-arrow {
    transform: none;
  }
}
</style>
