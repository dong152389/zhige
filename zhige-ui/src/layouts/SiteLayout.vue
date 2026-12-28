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

    <SearchModal v-model:open="searchOpen" />
  </div>
</template>
