<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  NTag,
  type FormInst,
  type FormItemRule,
  type FormRules,
} from 'naive-ui'
import { ExternalLink, KeyRound, Save, UserRound } from 'lucide-vue-next'
import WorkspaceLayout from '@/layouts/WorkspaceLayout.vue'
import { ApiError } from '@/api/http'
import { changePassword, updateProfile } from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { toastSuccess } from '@/utils/feedback'
import { formatDate, getAvatarInitial } from '@/utils/format'

const router = useRouter()
const authStore = useAuthStore()

const profileFormRef = ref<FormInst | null>(null)
const profileSaving = ref(false)
const profileError = ref('')
const avatarLoadFailed = ref(false)

const profileModel = reactive({
  nickname: '',
  bio: '',
  avatarUrl: '',
})

const passwordFormRef = ref<FormInst | null>(null)
const passwordSaving = ref(false)
const passwordError = ref('')

const passwordModel = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

function syncProfileFromStore(): void {
  const user = authStore.user
  if (!user) return
  profileModel.nickname = user.nickname || ''
  profileModel.bio = user.bio || ''
  profileModel.avatarUrl = user.avatarUrl || ''
}

watch(
  () => authStore.user,
  () => {
    syncProfileFromStore()
  },
  { immediate: true },
)

watch(
  () => profileModel.avatarUrl,
  () => {
    avatarLoadFailed.value = false
  },
)

const previewAvatarUrl = computed(() => {
  const url = profileModel.avatarUrl.trim()
  if (!url) return ''
  if (url.startsWith('https://') || url.startsWith('http://') || url.startsWith('/')) {
    return url
  }
  return ''
})

const showPreviewImage = computed(() => Boolean(previewAvatarUrl.value && !avatarLoadFailed.value))

const profileDisplayName = computed(
  () => profileModel.nickname.trim() || authStore.user?.username || '用户',
)

const profileRules: FormRules = {
  nickname: [
    {
      required: true,
      message: '昵称不能为空',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      max: 64,
      message: '昵称最多 64 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  bio: [
    {
      max: 256,
      message: '个人简介最多 256 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  avatarUrl: [
    {
      max: 512,
      message: '头像地址过长',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        const trimmed = value?.trim() ?? ''
        if (!trimmed) return true
        if (
          trimmed.startsWith('https://') ||
          trimmed.startsWith('http://') ||
          (trimmed.startsWith('/') && !trimmed.startsWith('//'))
        ) {
          return true
        }
        return new Error('请输入以 http://、https:// 或 / 开头的有效地址')
      },
      trigger: ['blur', 'input'],
    },
  ],
}

const passwordRules: FormRules = {
  oldPassword: [
    {
      required: true,
      message: '请输入当前密码',
      trigger: ['blur', 'input'],
    },
  ],
  newPassword: [
    {
      required: true,
      message: '请输入新密码',
      trigger: ['blur', 'input'],
    },
    {
      min: 8,
      max: 64,
      message: '新密码长度需在 8–64 位之间',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || value !== passwordModel.oldPassword) return true
        return new Error('新密码不能与当前密码相同')
      },
      trigger: ['blur', 'input'],
    },
  ],
  confirmPassword: [
    {
      required: true,
      message: '请再次输入新密码',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (!value || value === passwordModel.newPassword) return true
        return new Error('两次输入的新密码不一致')
      },
      trigger: ['blur', 'input'],
    },
  ],
}

async function handleSaveProfile(): Promise<void> {
  profileError.value = ''
  try {
    await profileFormRef.value?.validate()
  } catch {
    return
  }

  profileSaving.value = true
  try {
    const updated = await updateProfile({
      nickname: profileModel.nickname.trim(),
      bio: profileModel.bio.trim(),
      avatarUrl: profileModel.avatarUrl.trim(),
    })
    authStore.setUser(updated)
    toastSuccess('个人资料已保存')
  } catch (error: unknown) {
    profileError.value = error instanceof ApiError ? error.message : '保存失败，请稍后重试'
  } finally {
    profileSaving.value = false
  }
}

async function handleChangePassword(): Promise<void> {
  passwordError.value = ''
  try {
    await passwordFormRef.value?.validate()
  } catch {
    return
  }

  passwordSaving.value = true
  try {
    await changePassword({
      oldPassword: passwordModel.oldPassword,
      newPassword: passwordModel.newPassword,
    })
    authStore.clearSession()
    toastSuccess('密码已修改，请使用新密码重新登录')
    await router.push('/login')
  } catch (error: unknown) {
    passwordError.value = error instanceof ApiError ? error.message : '修改密码失败，请稍后重试'
  } finally {
    passwordSaving.value = false
  }
}
</script>

<template>
  <WorkspaceLayout title="账号设置" subtitle="管理你的公开资料与登录安全">
    <template #header-actions>
      <RouterLink
        v-if="authStore.user"
        :to="`/@${authStore.user.username}`"
        class="inline-flex h-[34px] items-center gap-1.5 rounded-control border border-line bg-elevated px-3 text-[12.5px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
      >
        <ExternalLink :size="13" />
        <span class="hidden sm:inline">个人主页</span>
      </RouterLink>
    </template>

    <div class="space-y-6 max-w-[760px]">
      <!-- 公开资料卡片 -->
      <section class="rounded-card border border-line bg-elevated p-6 shadow-soft sm:p-7">
        <div class="flex items-start gap-3 border-b border-line-subtle pb-4">
          <span
            class="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-control bg-accent-soft text-accent-text"
          >
            <UserRound :size="17" :stroke-width="1.85" />
          </span>
          <div>
            <h2 class="text-[15.5px] font-semibold tracking-tight text-ink-primary">公开资料</h2>
            <p class="mt-0.5 text-[12.5px] text-ink-muted">
              这些信息将展示在你的个人主页与公开知识库阅读页。
            </p>
          </div>
        </div>

        <div
          v-if="authStore.user"
          class="mt-5 flex flex-col gap-4 rounded-control border border-line-subtle bg-subtle/60 p-4 sm:flex-row sm:items-center"
        >
          <div
            class="flex h-16 w-16 shrink-0 items-center justify-center overflow-hidden rounded-full border border-accent-border bg-accent-soft text-[22px] font-semibold text-accent-text"
          >
            <img
              v-if="showPreviewImage"
              :src="previewAvatarUrl"
              :alt="profileDisplayName"
              class="h-full w-full object-cover"
              @error="avatarLoadFailed = true"
            />
            <span v-else>{{ getAvatarInitial(profileDisplayName) }}</span>
          </div>

          <div class="min-w-0 flex-1">
            <div class="flex flex-wrap items-center gap-2">
              <span class="truncate text-[15px] font-semibold text-ink-primary">
                {{ profileDisplayName }}
              </span>
              <NTag
                size="small"
                :bordered="false"
                :type="authStore.isAdmin ? 'success' : 'default'"
              >
                {{ authStore.isAdmin ? '管理员' : '普通用户' }}
              </NTag>
            </div>
            <p class="mt-0.5 font-mono text-[12px] text-ink-muted">
              @{{ authStore.user.username }} · {{ authStore.user.email }}
            </p>
            <p class="mt-0.5 text-[12px] text-ink-faint">
              加入于 {{ formatDate(authStore.user.createdAt) }}
            </p>
          </div>
        </div>

        <NAlert
          v-if="profileError"
          type="error"
          :show-icon="true"
          closable
          class="mt-4"
          @close="profileError = ''"
        >
          {{ profileError }}
        </NAlert>

        <NForm
          ref="profileFormRef"
          :model="profileModel"
          :rules="profileRules"
          :show-require-mark="false"
          class="mt-5"
          @submit.prevent="handleSaveProfile"
        >
          <NFormItem path="nickname" label="显示昵称">
            <NInput
              v-model:value="profileModel.nickname"
              placeholder="输入对外展示的昵称"
              maxlength="64"
              show-count
              :disabled="profileSaving"
            />
          </NFormItem>

          <NFormItem path="avatarUrl" label="头像地址（URL）">
            <NInput
              v-model:value="profileModel.avatarUrl"
              placeholder="https://example.com/avatar.png（留空使用文字头像）"
              clearable
              :disabled="profileSaving"
            />
          </NFormItem>

          <NFormItem path="bio" label="个人简介">
            <NInput
              v-model:value="profileModel.bio"
              type="textarea"
              placeholder="简单介绍一下你正在沉淀的技术领域或写作方向"
              :autosize="{ minRows: 3, maxRows: 5 }"
              maxlength="256"
              show-count
              :disabled="profileSaving"
            />
          </NFormItem>

          <div class="flex items-center justify-end gap-2 pt-1">
            <NButton
              secondary
              :disabled="profileSaving"
              @click="syncProfileFromStore"
            >
              还原
            </NButton>
            <NButton
              type="primary"
              attr-type="submit"
              :loading="profileSaving"
            >
              <template #icon><Save :size="15" /></template>
              保存资料
            </NButton>
          </div>
        </NForm>
      </section>

      <!-- 修改密码卡片 -->
      <section class="rounded-card border border-line bg-elevated p-6 shadow-soft sm:p-7">
        <div class="flex items-start gap-3 border-b border-line-subtle pb-4">
          <span
            class="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-control bg-muted text-ink-secondary"
          >
            <KeyRound :size="17" :stroke-width="1.85" />
          </span>
          <div>
            <h2 class="text-[15.5px] font-semibold tracking-tight text-ink-primary">修改密码</h2>
            <p class="mt-0.5 text-[12.5px] text-ink-muted">
              定期更新高强度密码可提升账号安全性。
            </p>
          </div>
        </div>

        <NAlert type="info" :show-icon="true" class="mt-4">
          修改密码后，当前设备及其他设备上的刷新令牌将立即失效，需要使用新密码重新登录。
        </NAlert>

        <NAlert
          v-if="passwordError"
          type="error"
          :show-icon="true"
          closable
          class="mt-4"
          @close="passwordError = ''"
        >
          {{ passwordError }}
        </NAlert>

        <NForm
          ref="passwordFormRef"
          :model="passwordModel"
          :rules="passwordRules"
          :show-require-mark="false"
          class="mt-5"
          @submit.prevent="handleChangePassword"
        >
          <NFormItem path="oldPassword" label="当前密码">
            <NInput
              v-model:value="passwordModel.oldPassword"
              type="password"
              show-password-on="click"
              placeholder="请输入当前登录密码"
              :disabled="passwordSaving"
              :input-props="{ autocomplete: 'current-password' }"
            />
          </NFormItem>

          <div class="grid gap-x-4 sm:grid-cols-2">
            <NFormItem path="newPassword" label="新密码">
              <NInput
                v-model:value="passwordModel.newPassword"
                type="password"
                show-password-on="click"
                placeholder="至少 8 位字符"
                :disabled="passwordSaving"
                :input-props="{ autocomplete: 'new-password' }"
              />
            </NFormItem>

            <NFormItem path="confirmPassword" label="确认新密码">
              <NInput
                v-model:value="passwordModel.confirmPassword"
                type="password"
                show-password-on="click"
                placeholder="再次输入新密码"
                :disabled="passwordSaving"
                :input-props="{ autocomplete: 'new-password' }"
              />
            </NFormItem>
          </div>

          <div class="flex justify-end pt-1">
            <NButton
              type="primary"
              attr-type="submit"
              :loading="passwordSaving"
            >
              更新密码并重新登录
            </NButton>
          </div>
        </NForm>
      </section>
    </div>
  </WorkspaceLayout>
</template>
