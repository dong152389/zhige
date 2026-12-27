<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  type FormInst,
  type FormItemRule,
  type FormRules,
} from 'naive-ui'
import { ArrowLeft } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { sendVerificationCode } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { ErrorCode } from '@/types/api'
import { toastSuccess } from '@/utils/feedback'
import { resolveSafeRedirect } from '@/utils/format'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const USERNAME_PATTERN = /^[a-zA-Z0-9_-]{3,32}$/
const CODE_PATTERN = /^\d{6}$/

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const formRef = ref<FormInst | null>(null)
const submitting = ref(false)
const sendingCode = ref(false)
const countdown = ref(0)
const errorMessage = ref('')
const codeSentHint = ref('')
const registrationDisabled = ref(false)

let timerId: number | null = null

const formModel = reactive({
  email: '',
  code: '',
  username: '',
  nickname: '',
  password: '',
  confirmPassword: '',
})

const sendCodeDisabled = computed(
  () => registrationDisabled.value || sendingCode.value || countdown.value > 0 || submitting.value,
)

const sendCodeLabel = computed(() => {
  if (countdown.value > 0) return `${countdown.value}s 后重发`
  return '发送验证码'
})

const rules: FormRules = {
  email: [
    {
      required: true,
      message: '请输入邮箱地址',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || EMAIL_PATTERN.test(value.trim())) return true
        return new Error('请输入有效的邮箱格式')
      },
      trigger: ['blur', 'input'],
    },
  ],
  code: [
    {
      required: true,
      message: '请输入 6 位邮箱验证码',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || CODE_PATTERN.test(value.trim())) return true
        return new Error('验证码为 6 位数字')
      },
      trigger: ['blur', 'input'],
    },
  ],
  username: [
    {
      required: true,
      message: '请输入用户名',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || USERNAME_PATTERN.test(value.trim())) return true
        return new Error('仅支持 3–32 位字母、数字、下划线或连字符')
      },
      trigger: ['blur', 'input'],
    },
  ],
  nickname: [
    {
      max: 64,
      message: '昵称最多 64 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  password: [
    {
      required: true,
      message: '请设置登录密码',
      trigger: ['blur', 'input'],
    },
    {
      min: 8,
      max: 64,
      message: '密码长度需在 8–64 位之间',
      trigger: ['blur', 'input'],
    },
  ],
  confirmPassword: [
    {
      required: true,
      message: '请再次输入密码',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || value === formModel.password) return true
        return new Error('两次输入的密码不一致')
      },
      trigger: ['blur', 'input'],
    },
  ],
}

function stopCountdown(): void {
  if (timerId !== null) {
    window.clearInterval(timerId)
    timerId = null
  }
}

function startCountdown(seconds = 60): void {
  stopCountdown()
  countdown.value = seconds
  timerId = window.setInterval(() => {
    if (countdown.value <= 1) {
      countdown.value = 0
      stopCountdown()
      return
    }
    countdown.value -= 1
  }, 1000)
}

async function handleSendCode(): Promise<void> {
  errorMessage.value = ''
  codeSentHint.value = ''

  const email = formModel.email.trim()
  if (!EMAIL_PATTERN.test(email)) {
    errorMessage.value = '请先输入有效的邮箱地址'
    return
  }

  sendingCode.value = true
  try {
    await sendVerificationCode(email)
    codeSentHint.value = `验证码已发送至 ${email}（本地开发关闭 SMTP 时请查看后端控制台日志）`
    startCountdown(60)
  } catch (error: unknown) {
    if (error instanceof ApiError) {
      if (error.code === ErrorCode.REGISTRATION_DISABLED) {
        registrationDisabled.value = true
        errorMessage.value = ''
      } else {
        errorMessage.value = error.message
      }
    } else {
      errorMessage.value = '验证码发送失败，请稍后重试'
    }
  } finally {
    sendingCode.value = false
  }
}

async function handleSubmit(): Promise<void> {
  if (registrationDisabled.value) return
  errorMessage.value = ''
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  submitting.value = true
  try {
    const nickname = formModel.nickname.trim()
    await authStore.register({
      email: formModel.email.trim(),
      code: formModel.code.trim(),
      username: formModel.username.trim(),
      password: formModel.password,
      nickname: nickname || undefined,
    })
    toastSuccess('注册成功，欢迎来到知阁')
    const target = resolveSafeRedirect(route.query.redirect, '/workspace')
    await router.push(target)
  } catch (error: unknown) {
    if (error instanceof ApiError) {
      if (error.code === ErrorCode.REGISTRATION_DISABLED) {
        registrationDisabled.value = true
        errorMessage.value = ''
      } else {
        errorMessage.value = error.message
      }
    } else {
      errorMessage.value = '注册失败，请稍后重试'
    }
  } finally {
    submitting.value = false
  }
}

onBeforeUnmount(() => {
  stopCountdown()
})

const loginLink = () => {
  const redirect = route.query.redirect
  return typeof redirect === 'string' && redirect
    ? { path: '/login', query: { redirect } }
    : { path: '/login' }
}
</script>

<template>
  <div class="min-h-screen flex flex-col bg-subtle zg-dot-bg text-ink-primary">
    <header class="flex h-[56px] items-center justify-between px-4 sm:px-6">
      <RouterLink to="/" class="inline-flex items-center">
        <BrandMark :size="24" show-label />
      </RouterLink>
      <div class="flex items-center gap-2">
        <ThemeToggle />
        <RouterLink
          to="/"
          class="inline-flex h-[34px] items-center gap-1.5 rounded-control border border-line bg-elevated/80 px-3 text-[13px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
        >
          <ArrowLeft :size="14" />
          返回广场
        </RouterLink>
      </div>
    </header>

    <main class="flex flex-1 items-center justify-center px-4 py-8 sm:py-10">
      <div class="w-full max-w-[448px] rounded-card border border-line bg-elevated p-7 shadow-card sm:p-8">
        <div class="mb-6 flex flex-col items-center text-center">
          <BrandMark :size="36" class="mb-3" />
          <h1 class="text-[20px] font-semibold tracking-tight text-ink-primary">创建知阁账号</h1>
          <p class="mt-1 text-[13px] text-ink-muted">
            拥有你的专属
            <code class="rounded bg-muted px-1.5 py-0.5 font-mono text-[12px] text-accent-text">
              /@username
            </code>
            知识空间
          </p>
        </div>

        <NAlert v-if="registrationDisabled" type="warning" title="暂未开放注册" :show-icon="true" class="mb-4">
          管理员当前已关闭新用户注册（<code>40303</code>）。如已有账号，请返回登录页继续使用。
        </NAlert>

        <NAlert
          v-else-if="errorMessage"
          type="error"
          :show-icon="true"
          closable
          class="mb-4"
          @close="errorMessage = ''"
        >
          {{ errorMessage }}
        </NAlert>

        <NAlert
          v-if="codeSentHint && !registrationDisabled"
          type="success"
          :show-icon="true"
          closable
          class="mb-4"
          @close="codeSentHint = ''"
        >
          {{ codeSentHint }}
        </NAlert>

        <NForm
          ref="formRef"
          :model="formModel"
          :rules="rules"
          :show-require-mark="false"
          @submit.prevent="handleSubmit"
        >
          <NFormItem path="email" label="邮箱">
            <NInput
              v-model:value="formModel.email"
              placeholder="name@example.com"
              size="large"
              :disabled="registrationDisabled || submitting"
              :input-props="{ autocomplete: 'email' }"
            />
          </NFormItem>

          <NFormItem path="code" label="邮箱验证码">
            <div class="flex w-full gap-2">
              <NInput
                v-model:value="formModel.code"
                placeholder="6 位数字验证码"
                :maxlength="6"
                size="large"
                :disabled="registrationDisabled || submitting"
                :input-props="{ inputmode: 'numeric', autocomplete: 'one-time-code' }"
              />
              <NButton
                size="large"
                secondary
                class="shrink-0 min-w-[112px]"
                :loading="sendingCode"
                :disabled="sendCodeDisabled"
                @click="handleSendCode"
              >
                {{ sendCodeLabel }}
              </NButton>
            </div>
          </NFormItem>

          <div class="grid gap-x-3 sm:grid-cols-2">
            <NFormItem path="username" label="用户名">
              <NInput
                v-model:value="formModel.username"
                placeholder="alice"
                size="large"
                :disabled="registrationDisabled || submitting"
                :input-props="{ autocomplete: 'username' }"
              />
            </NFormItem>

            <NFormItem path="nickname" label="显示昵称（选填）">
              <NInput
                v-model:value="formModel.nickname"
                placeholder="留空则使用用户名"
                size="large"
                :disabled="registrationDisabled || submitting"
              />
            </NFormItem>
          </div>

          <NFormItem path="password" label="登录密码">
            <NInput
              v-model:value="formModel.password"
              type="password"
              show-password-on="click"
              placeholder="至少 8 位字符"
              size="large"
              :disabled="registrationDisabled || submitting"
              :input-props="{ autocomplete: 'new-password' }"
            />
          </NFormItem>

          <NFormItem path="confirmPassword" label="确认密码">
            <NInput
              v-model:value="formModel.confirmPassword"
              type="password"
              show-password-on="click"
              placeholder="再次输入登录密码"
              size="large"
              :disabled="registrationDisabled || submitting"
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
            :disabled="registrationDisabled"
            class="mt-2"
          >
            注册账号
          </NButton>
        </NForm>

        <p class="mt-6 text-center text-[13px] text-ink-muted">
          已有账号？
          <RouterLink
            :to="loginLink()"
            class="font-medium text-accent-text hover:text-accent-hover transition-colors"
          >
            返回登录
          </RouterLink>
        </p>
      </div>
    </main>
  </div>
</template>
