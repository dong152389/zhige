<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  type FormInst,
  type FormRules,
} from 'naive-ui'
import { ArrowLeft } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastSuccess } from '@/utils/feedback'
import { resolveSafeRedirect } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const formRef = ref<FormInst | null>(null)
const loading = ref(false)
const errorMessage = ref('')

const formModel = reactive({
  account: '',
  password: '',
})

const rules: FormRules = {
  account: [
    {
      required: true,
      message: '请输入用户名或邮箱',
      trigger: ['blur', 'input'],
      transform: (value: string) => value.trim(),
    },
  ],
  password: [
    {
      required: true,
      message: '请输入登录密码',
      trigger: ['blur', 'input'],
    },
  ],
}

async function handleSubmit(): Promise<void> {
  errorMessage.value = ''
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  loading.value = true
  try {
    const user = await authStore.login({
      account: formModel.account.trim(),
      password: formModel.password,
    })
    toastSuccess(`欢迎回来，${user.nickname || user.username}`)
    const target = resolveSafeRedirect(route.query.redirect, '/notes')
    await router.push(target)
  } catch (error: unknown) {
    errorMessage.value = error instanceof ApiError ? error.message : '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="min-h-screen flex flex-col bg-subtle zg-dot-bg text-ink-primary">
    <header class="flex h-[56px] items-center justify-between px-4 sm:px-6">
      <RouterLink to="/" class="inline-flex items-center">
        <BrandMark :size="24" :label="siteStore.site.title" show-label />
      </RouterLink>
      <div class="flex items-center gap-2">
        <ThemeToggle />
        <RouterLink
          to="/"
          class="inline-flex h-[34px] items-center gap-1.5 rounded-control border border-line bg-elevated/80 px-3 text-[13px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
        >
          <ArrowLeft :size="14" />
          返回首页
        </RouterLink>
      </div>
    </header>

    <main class="flex flex-1 items-center justify-center px-4 py-10">
      <div class="w-full max-w-[400px] rounded-card border border-line bg-elevated p-7 shadow-card sm:p-8">
        <div class="mb-6 flex flex-col items-center text-center">
          <BrandMark :size="36" class="mb-3" />
          <h1 class="text-[20px] font-semibold tracking-tight text-ink-primary">
            站长登录
          </h1>
          <p class="mt-1 text-[13px] text-ink-muted">
            登录后可在「{{ siteStore.site.title }}」原地管理目录与编辑发布
          </p>
        </div>

        <NAlert
          v-if="errorMessage"
          type="error"
          :show-icon="true"
          closable
          class="mb-4"
          @close="errorMessage = ''"
        >
          {{ errorMessage }}
        </NAlert>

        <NForm
          ref="formRef"
          :model="formModel"
          :rules="rules"
          :show-require-mark="false"
          @submit.prevent="handleSubmit"
        >
          <NFormItem path="account" label="用户名或邮箱">
            <NInput
              v-model:value="formModel.account"
              placeholder="admin 或 admin@example.com"
              size="large"
              :disabled="loading"
              :input-props="{ autocomplete: 'username' }"
              @keydown.enter="handleSubmit"
            />
          </NFormItem>

          <NFormItem path="password" label="密码">
            <NInput
              v-model:value="formModel.password"
              type="password"
              show-password-on="click"
              placeholder="请输入登录密码"
              size="large"
              :disabled="loading"
              :input-props="{ autocomplete: 'current-password' }"
              @keydown.enter="handleSubmit"
            />
          </NFormItem>

          <NButton
            type="primary"
            block
            size="large"
            attr-type="submit"
            :loading="loading"
            class="mt-2"
          >
            登录
          </NButton>
        </NForm>
      </div>
    </main>
  </div>
</template>
