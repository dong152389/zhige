<script setup lang="ts">
/**
 * 全站通用门面与管理页外层布局组件。
 * 包含顶部导航栏、主体内容插槽、全站通用页脚与全局搜索弹窗。
 */
import { ref } from 'vue'
import SearchModal from '@/components/common/SearchModal.vue'
import SiteFooter from '@/components/common/SiteFooter.vue'
import SiteHeader from '@/components/common/SiteHeader.vue'

const searchOpen = ref(false)
</script>

<template>
  <div class="zg-page-stage min-h-screen flex flex-col text-ink-primary">
    <SiteHeader @open-search="searchOpen = true" />

    <main class="flex-1">
      <slot :open-search="() => (searchOpen = true)" />
    </main>

    <SiteFooter />

    <!-- 仅供自动爬虫链接追踪踩雷的隐蔽蜜罐链接（对人类用户与读屏设备完全不可见） -->
    <a
      href="/api/notes/export"
      rel="nofollow noopener noreferrer"
      aria-hidden="true"
      tabindex="-1"
      class="zg-hp-link"
    >
      archive-export
    </a>

    <SearchModal v-model:open="searchOpen" />
  </div>
</template>

<style scoped>
.zg-hp-link {
  position: fixed;
  left: -9999px;
  top: -9999px;
  width: 1px;
  height: 1px;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
}
</style>
