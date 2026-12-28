<script setup lang="ts">
/**
 * 首次登录强制修改默认管理员账号、邮箱与密码的初始化安全视图组件。
 * 未完成修改前，路由守卫与后端鉴权拦截器均会阻止进入站点其他功能页。
 */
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
import { LogOut, ShieldAlert } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { ApiError } from '@/api/http'
import { completeInitialCredentials } from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastSuccess } from '@/utils/feedback'
import { resolveSafeRedirect } from '@/utils/format'

const DEFAULT_ADMIN_USERNAME = 'admin'
const DEFAULT_ADMIN_EMAIL = 'admin@zhige.local'
const USERNAME_PATTERN = /^[a-zA-Z0-9_-]{3,32}$/
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const formRef = ref<FormInst | null>(null)
const submitting = ref(false)
const errorMessage = ref('')

const formModel = reactive({
  currentPassword: '',
  username: '',
  email: '',
  newPassword: '',
  confirmPassword: '',
})

const rules: FormRules = {
  currentPassword: [
    {
      required: true,
      message: '请输入当前登录密码',
      trigger: ['blur', 'input'],
    },
  ],
  username: [
    {
      required: true,
      message: '请输入新的管理员用户名',
      trigger: ['blur', 'input'],
      transform: (value: string) => value.trim(),
    },
    {
      validator: (_rule, value: string) => {
        const trimmed = value.trim()
        if (!USERNAME_PATTERN.test(trimmed)) {
          return new Error('用户名需为 3-32 位字母、数字、下划线或短横线')
        }
        if (
          trimmed.toLowerCase() === DEFAULT_ADMIN_USERNAME ||
          trimmed.toLowerCase() === (authStore.user?.username ?? '').toLowerCase()
        ) {
          return new Error('不能继续使用默认用户名，请设置新的用户名')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
  email: [
    {
      required: true,
      message: '请输入新的管理员邮箱',
      trigger: ['blur', 'input'],
      transform: (value: string) => value.trim(),
    },
    {
      validator: (_rule, value: string) => {
        const normalized = value.trim().toLowerCase()
        if (!EMAIL_PATTERN.test(normalized) || normalized.length > 128) {
          return new Error('请输入有效的邮箱地址')
        }
        if (
          normalized === DEFAULT_ADMIN_EMAIL ||
          normalized === (authStore.user?.email ?? '').toLowerCase()
        ) {
          return new Error('不能继续使用默认邮箱，请设置新的常用邮箱')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
  newPassword: [
    {
      required: true,
      message: '请输入新的登录密码',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule, value: string) => {
        if (value.length < 8 || value.length > 64) {
          return new Error('新密码长度需为 8-64 位')
        }
        if (formModel.currentPassword && value === formModel.currentPassword) {
          return new Error('新密码不能与当前密码相同')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
  confirmPassword: [
    {
      validator: (_rule, value: string) => {
        if (!value) {
          return new Error('请再次输入新密码')
        }
        if (value !== formModel.newPassword) {
          return new Error('两次输入的新密码不一致')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

/**
 * 校验并提交首次安全凭证修改，成功后更新会话令牌并进入目标页面。
 *
 * @returns 异步提交流程完成后的 Promise
 */
async function handleSubmit(): Promise<void> {
  errorMessage.value = ''
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  submitting.value = true
  try {
    const session = await completeInitialCredentials({
      currentPassword: formModel.currentPassword,
      username: formModel.username.trim(),
      email: formModel.email.trim().toLowerCase(),
      newPassword: formModel.newPassword,
    })
    authStore.setAuthSession(session)
    toastSuccess('账号、邮箱与密码已更新，初始化完成')
    const target = resolveSafeRedirect(route.query.redirect, '/notes')
    await router.replace(target)
  } catch (error: unknown) {
    errorMessage.value = error instanceof ApiError ? error.message : '修改失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}

/**
 * 退出当前默认管理员会话并返回首页。
 *
 * @returns 异步退出完成后的 Promise
 */
async function handleLogout(): Promise<void> {
  await authStore.logout()
  toastSuccess('已退出登录')
  await router.replace('/')
}
</script>

<template>
  <div class="min-h-screen flex flex-col bg-subtle zg-dot-bg text-ink-primary">
    <header class="flex h-[56px] items-center justify-between px-4 sm:px-6">
      <div class="inline-flex items-center py-1">
        <BrandMark :size="24" :label="siteStore.site.title" show-label />
      </div>
      <div class="flex items-center gap-2">
        <ThemeToggle />
        <button
          type="button"
          class="inline-flex h-[34px] cursor-pointer items-center gap-1.5 rounded-control border border-line bg-elevated/80 px-3 text-[13px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
          :disabled="submitting"
          @click="handleLogout"
        >
          <LogOut :size="14" />
          退出登录
        </button>
      </div>
    </header>

    <main class="flex flex-1 items-center justify-center px-4 py-10">
      <div class="w-full max-w-[460px] rounded-card border border-line bg-elevated p-7 shadow-card sm:p-8">
        <div class="mb-5 flex flex-col items-center text-center">
          <div class="mb-3 flex h-11 w-11 items-center justify-center rounded-xl border border-amber-500/25 bg-amber-500/10 text-amber-600 dark:text-amber-400">
            <ShieldAlert :size="22" :stroke-width="1.9" />
          </div>
          <h1 class="text-[20px] font-semibold tracking-tight text-ink-primary">
            首次登录安全初始化
          </h1>
          <p class="mt-1.5 text-[13px] leading-relaxed text-ink-muted">
            当前账号正在使用系统默认凭证（<code class="font-mono text-ink-secondary">{{ authStore.user?.username || 'admin' }}</code>）。为保障站点安全，请立即修改用户名、邮箱与密码后再继续使用。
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
          <NFormItem path="currentPassword" label="当前密码">
            <NInput
              v-model:value="formModel.currentPassword"
              type="password"
              show-password-on="click"
              placeholder="请输入当前密码（默认 admin）"
              size="large"
              :disabled="submitting"
              :input-props="{ autocomplete: 'current-password' }"
            />
          </NFormItem>

          <NFormItem path="username" label="新用户名">
            <NInput
              v-model:value="formModel.username"
              placeholder="3-32 位字母、数字、下划线或短横线"
              size="large"
              :disabled="submitting"
              :input-props="{ autocomplete: 'username' }"
            />
          </NFormItem>

          <NFormItem path="email" label="新邮箱">
            <NInput
              v-model:value="formModel.email"
              placeholder="name@example.com"
              size="large"
              :disabled="submitting"
              :input-props="{ autocomplete: 'email' }"
            />
          </NFormItem>

          <NFormItem path="newPassword" label="新密码">
            <NInput
              v-model:value="formModel.newPassword"
              type="password"
              show-password-on="click"
              placeholder="请输入 8-64 位新密码"
              size="large"
              :disabled="submitting"
              :input-props="{ autocomplete: 'new-password' }"
            />
          </NFormItem>

          <NFormItem path="confirmPassword" label="确认新密码">
            <NInput
              v-model:value="formModel.confirmPassword"
              type="password"
              show-password-on="click"
              placeholder="请再次输入新密码"
              size="large"
              :disabled="submitting"
              :input-props="{ autocomplete: 'new-password' }"
              @keydown.enter="handleSubmit"
            />
          </NFormItem>

          <NButton
            type="primary"
            block
            size="large"
            attr-type="submit"
            :loading="submitting"
            class="mt-2"
          >
            确认修改并进入系统
          </NButton>
        </NForm>
      </div>
    </main>
  </div>
</template>
