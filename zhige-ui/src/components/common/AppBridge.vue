<script setup lang="ts">
/**
 * 应用全局能力桥接组件。
 * 在 Naive UI 消息上下文内注册全局提示实例，监听登录态过期回调，并在挂载时拉取当前站长信息。
 */
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useMessage } from 'naive-ui'
import { onAuthExpired } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { registerMessageApi, toastWarning } from '@/utils/feedback'

const message = useMessage()
const router = useRouter()
const authStore = useAuthStore()

registerMessageApi(message)

onAuthExpired(() => {
  const hadSession = Boolean(authStore.accessToken || authStore.refreshToken || authStore.user)
  authStore.clearSession()

  if (hadSession) {
    toastWarning('登录状态已过期，请重新登录')
  }

  const current = router.currentRoute.value
  if (current.meta.requiresAuth && current.name !== 'login') {
    void router.push({
      name: 'login',
      query: { redirect: current.fullPath },
    })
  }
})

onMounted(() => {
  if ((authStore.accessToken || authStore.refreshToken) && !authStore.initialized) {
    void authStore.fetchMe()
  }
})
</script>

<template>
  <slot />
</template>
