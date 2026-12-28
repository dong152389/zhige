<script setup lang="ts">
/**
 * 站点与账号设置视图组件。
 * 提供站点基本信息、单图上传上限、顶栏自定义安全外链、站长资料头像以及修改密码三大配置表单。
 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  NButton,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  type FormInst,
  type FormRules,
} from 'naive-ui'
import { ArrowLeft, Globe, Link2, Plus, Shield, Trash2, Upload, User } from 'lucide-vue-next'
import { uploadImage } from '@/api/file'
import { ApiError } from '@/api/http'
import { changePassword, updateProfile } from '@/api/user'
import SiteLayout from '@/layouts/SiteLayout.vue'
import FileStorageConfigCard from '@/components/settings/FileStorageConfigCard.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { SiteNavLink } from '@/types/site'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'
import { getAvatarInitial, isSafeExternalUrl } from '@/utils/format'

const MAX_NAV_LINKS = 6

const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

// ---------- 1. 站点设置 ----------
const siteFormRef = ref<FormInst | null>(null)
const savingSite = ref(false)
const navLinkErrors = ref<string[]>([])
const siteForm = reactive({
  title: '',
  tagline: '',
  uploadMaxImageMb: 10,
  navLinks: [] as SiteNavLink[],
})

const siteRules: FormRules = {
  title: [
    {
      required: true,
      message: '请输入站点名称',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    { max: 40, message: '站点名称最多 40 个字符', trigger: ['blur', 'input'] },
  ],
  tagline: [{ max: 160, message: '标语最多 160 个字符', trigger: ['blur', 'input'] }],
}

/** 新增一条空白的顶栏自定义外链配置行（不超过上限数量）。 */
function addNavLink(): void {
  if (siteForm.navLinks.length >= MAX_NAV_LINKS) return
  siteForm.navLinks.push({ title: '', url: '' })
  navLinkErrors.value.push('')
}

/**
 * 移除指定索引位置的顶栏自定义外链配置行。
 *
 * @param index 待删除外链的数组索引
 */
function removeNavLink(index: number): void {
  siteForm.navLinks.splice(index, 1)
  navLinkErrors.value.splice(index, 1)
}

/**
 * 清除指定外链行当前的校验错误提示。
 *
 * @param index 目标外链的数组索引
 */
function clearNavLinkError(index: number): void {
  if (navLinkErrors.value[index]) {
    navLinkErrors.value[index] = ''
  }
}

/**
 * 校验输入地址是否为合法的 http 或 https 协议 URL。
 *
 * @param raw 原始 URL 字符串
 * @returns 地址合法时返回 true
 */
function isValidHttpUrl(raw: string): boolean {
  if (!isSafeExternalUrl(raw)) return false
  try {
    const parsed = new URL(raw.trim())
    return parsed.protocol === 'http:' || parsed.protocol === 'https:'
  } catch {
    return false
  }
}

/**
 * 校验并清洗全部顶栏自定义外链，若存在错误则写入行级错误数组。
 *
 * @returns 校验通过时返回清洗后的外链列表，否则返回 null
 */
function validateNavLinks(): SiteNavLink[] | null {
  const errors: string[] = []
  const cleaned: SiteNavLink[] = []
  let hasError = false

  for (const link of siteForm.navLinks) {
    const title = link.title.trim()
    const url = link.url.trim()
    if (!title) {
      errors.push('请输入外链名称')
      hasError = true
    } else if (title.length > 24) {
      errors.push('外链名称最多 24 个字符')
      hasError = true
    } else if (!url || !isValidHttpUrl(url)) {
      errors.push('请输入有效的 http:// 或 https:// 地址')
      hasError = true
    } else {
      errors.push('')
      cleaned.push({ title, url })
    }
  }

  navLinkErrors.value = errors
  return hasError ? null : cleaned
}

/**
 * 校验并保存站点基础设置与顶栏外链配置。
 *
 * @returns 异步保存完成后的 Promise
 */
async function handleSaveSite(): Promise<void> {
  try {
    await siteFormRef.value?.validate()
  } catch {
    return
  }

  const cleanedNavLinks = validateNavLinks()
  if (!cleanedNavLinks) {
    toastWarning('请先修正顶栏外链中的错误项')
    return
  }

  savingSite.value = true
  try {
    const updated = await siteStore.saveSettings({
      title: siteForm.title.trim(),
      tagline: siteForm.tagline.trim(),
      uploadMaxImageMb: siteForm.uploadMaxImageMb || 10,
      navLinks: cleanedNavLinks,
    })
    siteForm.navLinks = updated.navLinks.map((item) => ({
      title: item.title,
      url: item.url,
    }))
    navLinkErrors.value = siteForm.navLinks.map(() => '')
    toastSuccess('站点设置已更新')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存站点设置失败')
  } finally {
    savingSite.value = false
  }
}

// ---------- 2. 站长资料 ----------
const profileFormRef = ref<FormInst | null>(null)
const savingProfile = ref(false)
const uploadingAvatar = ref(false)
const avatarInputRef = ref<HTMLInputElement | null>(null)
const profileForm = reactive({
  nickname: '',
  bio: '',
  avatarUrl: '',
})

const profileRules: FormRules = {
  nickname: [
    {
      required: true,
      message: '请输入昵称',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    { max: 40, message: '昵称最多 40 个字符', trigger: ['blur', 'input'] },
  ],
  bio: [{ max: 200, message: '简介最多 200 个字符', trigger: ['blur', 'input'] }],
}

/** 触发隐藏的站长头像文件选择器。 */
function triggerAvatarUpload(): void {
  avatarInputRef.value?.click()
}

/**
 * 处理头像图片选择事件，前端拦截 SVG 后上传并回填预览 URL。
 *
 * @param event 原生 file input change 事件
 * @returns 异步上传完成后的 Promise
 */
async function handleAvatarChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement | null
  const file = input?.files?.[0]
  if (!file) return
  if (input) input.value = ''

  if (file.type === 'image/svg+xml' || /\.svg$/i.test(file.name)) {
    toastWarning('禁止上传 SVG，请选择 PNG / JPEG / GIF / WEBP 图片')
    return
  }

  uploadingAvatar.value = true
  try {
    const res = await uploadImage(file)
    profileForm.avatarUrl = res.url
    toastSuccess('头像已上传，请点击「保存资料」生效')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '头像上传失败')
  } finally {
    uploadingAvatar.value = false
  }
}

/**
 * 校验并保存站长昵称、简介与头像资料，并同步更新站点展示信息。
 *
 * @returns 异步保存完成后的 Promise
 */
async function handleSaveProfile(): Promise<void> {
  try {
    await profileFormRef.value?.validate()
  } catch {
    return
  }

  savingProfile.value = true
  try {
    const updated = await updateProfile({
      nickname: profileForm.nickname.trim(),
      bio: profileForm.bio.trim(),
      avatarUrl: profileForm.avatarUrl.trim(),
    })
    authStore.setUser(updated)
    siteStore.applySiteInfo({
      ...siteStore.site,
      ownerNickname: updated.nickname,
      ownerBio: updated.bio,
      ownerAvatarUrl: updated.avatarUrl,
    })
    toastSuccess('个人资料已保存')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '保存资料失败')
  } finally {
    savingProfile.value = false
  }
}

// ---------- 3. 修改密码 ----------
const pwdFormRef = ref<FormInst | null>(null)
const savingPwd = ref(false)
const pwdForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const pwdRules: FormRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: ['blur', 'input'] }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: ['blur', 'input'] },
    { min: 8, message: '新密码至少 8 位', trigger: ['blur', 'input'] },
  ],
  confirmPassword: [
    {
      validator: (_rule, value: string) => {
        if (!value) return new Error('请再次输入新密码')
        if (value !== pwdForm.newPassword) return new Error('两次输入的新密码不一致')
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

/**
 * 校验并提交修改密码请求，成功后注销当前会话并跳转至登录页。
 *
 * @returns 异步提交完成后的 Promise
 */
async function handleChangePassword(): Promise<void> {
  try {
    await pwdFormRef.value?.validate()
  } catch {
    return
  }

  savingPwd.value = true
  try {
    await changePassword({
      oldPassword: pwdForm.oldPassword,
      newPassword: pwdForm.newPassword,
    })
    toastSuccess('密码已修改，请使用新密码重新登录')
    await authStore.logout()
    await router.push('/login')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '修改密码失败')
  } finally {
    savingPwd.value = false
  }
}

onMounted(async () => {
  await Promise.all([siteStore.fetchSiteInfo(true), authStore.fetchMe(true)])
  siteForm.title = siteStore.site.title
  siteForm.tagline = siteStore.site.tagline
  siteForm.uploadMaxImageMb = siteStore.site.uploadMaxImageMb
  siteForm.navLinks = siteStore.site.navLinks.map((item) => ({
    title: item.title,
    url: item.url,
  }))
  navLinkErrors.value = siteForm.navLinks.map(() => '')

  if (authStore.user) {
    profileForm.nickname = authStore.user.nickname
    profileForm.bio = authStore.user.bio
    profileForm.avatarUrl = authStore.user.avatarUrl
  }
})
</script>

<template>
  <SiteLayout>
    <div class="mx-auto max-w-[780px] px-4 py-10 sm:px-6 sm:py-12">
      <div class="mb-8">
        <RouterLink
          to="/notes"
          class="mb-3 inline-flex items-center gap-1.5 text-[12.5px] font-medium text-ink-muted transition-colors hover:text-ink-primary"
        >
          <ArrowLeft :size="13.5" />
          返回笔记目录
        </RouterLink>
        <h1 class="text-[22px] font-bold tracking-tight text-ink-primary">站点与账号设置</h1>
        <p class="mt-1 text-[13.5px] text-ink-muted">
          管理站点名称、简介、文件存储方案、上传限制与站长登录凭据。
        </p>
      </div>

      <div class="space-y-6">
        <!-- 卡片 1：站点设置 -->
        <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
          <div class="mb-5 flex items-center gap-2.5 border-b border-line-subtle pb-4">
            <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-accent-soft text-accent-text">
              <Globe :size="16" />
            </span>
            <div>
              <h2 class="text-[15.5px] font-semibold text-ink-primary">站点设置</h2>
              <p class="text-[12.5px] text-ink-muted">保存后顶栏名称与首页信息将实时生效</p>
            </div>
          </div>

          <NForm
            ref="siteFormRef"
            :model="siteForm"
            :rules="siteRules"
            label-placement="top"
            :show-require-mark="false"
            @submit.prevent="handleSaveSite"
          >
            <NFormItem path="title" label="站点名称">
              <NInput
                v-model:value="siteForm.title"
                placeholder="例如：知阁"
                maxlength="40"
                :disabled="savingSite"
              />
            </NFormItem>

            <NFormItem path="tagline" label="首页标语 / Slogan">
              <NInput
                v-model:value="siteForm.tagline"
                type="textarea"
                :rows="2"
                placeholder="一句简洁的话介绍你的笔记与博客"
                maxlength="160"
                show-count
                :disabled="savingSite"
              />
            </NFormItem>

            <NFormItem path="uploadMaxImageMb" label="单张图片上传上限 (MB)">
              <NInputNumber
                v-model:value="siteForm.uploadMaxImageMb"
                :min="1"
                :max="50"
                :disabled="savingSite"
                class="w-[180px]"
              />
            </NFormItem>

            <!-- 顶栏自定义外链编辑器 -->
            <div class="mb-5 rounded-card border border-line-subtle bg-subtle/60 p-4">
              <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
                <div class="flex items-center gap-2">
                  <Link2 :size="14" class="text-ink-muted" />
                  <span class="text-[13px] font-semibold text-ink-primary">顶栏自定义外链</span>
                  <span class="font-mono text-[11px] text-ink-faint">
                    {{ siteForm.navLinks.length }}/{{ MAX_NAV_LINKS }}
                  </span>
                </div>
                <NButton
                  size="small"
                  secondary
                  :disabled="savingSite || siteForm.navLinks.length >= MAX_NAV_LINKS"
                  @click="addNavLink"
                >
                  <template #icon><Plus :size="13.5" /></template>
                  添加外链
                </NButton>
              </div>

              <div v-if="siteForm.navLinks.length > 0" class="space-y-2.5">
                <div
                  v-for="(link, idx) in siteForm.navLinks"
                  :key="`nav-link-${idx}`"
                  class="space-y-1"
                >
                  <div class="grid grid-cols-1 items-center gap-2 sm:grid-cols-[180px_minmax(0,1fr)_32px]">
                    <NInput
                      v-model:value="link.title"
                      size="small"
                      placeholder="名称，如：在线工具"
                      maxlength="24"
                      :disabled="savingSite"
                      @update:value="clearNavLinkError(idx)"
                    />
                    <NInput
                      v-model:value="link.url"
                      size="small"
                      placeholder="https://tools.eastfond.com"
                      maxlength="300"
                      :disabled="savingSite"
                      @update:value="clearNavLinkError(idx)"
                    />
                    <button
                      type="button"
                      class="inline-flex h-8 w-8 items-center justify-center rounded-md border border-transparent bg-transparent text-ink-faint cursor-pointer transition-colors hover:border-[var(--zg-callout-danger-border)] hover:bg-[var(--zg-callout-danger-bg)] hover:text-[var(--zg-callout-danger-title)] disabled:opacity-45"
                      aria-label="删除外链"
                      :disabled="savingSite"
                      @click="removeNavLink(idx)"
                    >
                      <Trash2 :size="14" />
                    </button>
                  </div>
                  <p
                    v-if="navLinkErrors[idx]"
                    class="pl-0.5 text-[11.5px] text-[var(--zg-callout-danger-title)]"
                  >
                    {{ navLinkErrors[idx] }}
                  </p>
                </div>
              </div>

              <p
                v-else
                class="rounded-md border border-dashed border-line px-3 py-3 text-center text-[12px] text-ink-faint"
              >
                暂未配置顶栏外链，支持最多 {{ MAX_NAV_LINKS }} 个 http(s):// 链接
              </p>
            </div>

            <div class="flex justify-end pt-1">
              <NButton type="primary" :loading="savingSite" attr-type="submit">
                保存站点设置
              </NButton>
            </div>
          </NForm>
        </section>

        <!-- 卡片 2：文件存储配置 -->
        <FileStorageConfigCard />

        <!-- 卡片 3：账号资料与密码 -->
        <section class="rounded-card border border-line bg-elevated p-6 sm:p-7">
          <div class="mb-5 flex items-center gap-2.5 border-b border-line-subtle pb-4">
            <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-muted text-ink-secondary">
              <User :size="16" />
            </span>
            <div>
              <h2 class="text-[15.5px] font-semibold text-ink-primary">站长资料</h2>
              <p class="text-[12.5px] text-ink-muted">展示于首页作者徽标与右上角账户菜单</p>
            </div>
          </div>

          <div class="mb-5 flex items-center gap-4">
            <span class="inline-flex h-14 w-14 shrink-0 items-center justify-center overflow-hidden rounded-full border border-accent-border bg-accent-soft text-[20px] font-semibold text-accent-text">
              <img
                v-if="profileForm.avatarUrl"
                :src="profileForm.avatarUrl"
                :alt="profileForm.nickname"
                class="h-full w-full object-cover"
              />
              <template v-else>{{ getAvatarInitial(profileForm.nickname) }}</template>
            </span>
            <div class="flex flex-wrap items-center gap-2">
              <NButton size="small" secondary :loading="uploadingAvatar" @click="triggerAvatarUpload">
                <template #icon><Upload :size="13.5" /></template>
                上传头像
              </NButton>
              <NButton
                v-if="profileForm.avatarUrl"
                size="small"
                quaternary
                @click="profileForm.avatarUrl = ''"
              >
                清除头像
              </NButton>
              <input
                ref="avatarInputRef"
                type="file"
                accept="image/png,image/jpeg,image/gif,image/webp"
                class="hidden"
                @change="handleAvatarChange"
              />
            </div>
          </div>

          <NForm
            ref="profileFormRef"
            :model="profileForm"
            :rules="profileRules"
            label-placement="top"
            :show-require-mark="false"
            @submit.prevent="handleSaveProfile"
          >
            <NFormItem path="nickname" label="昵称">
              <NInput
                v-model:value="profileForm.nickname"
                placeholder="你的显示名称"
                maxlength="40"
                :disabled="savingProfile"
              />
            </NFormItem>

            <NFormItem path="bio" label="个人简介">
              <NInput
                v-model:value="profileForm.bio"
                type="textarea"
                :rows="2"
                placeholder="一句话介绍你自己"
                maxlength="200"
                show-count
                :disabled="savingProfile"
              />
            </NFormItem>

            <div class="flex justify-end pt-1">
              <NButton type="primary" secondary :loading="savingProfile" attr-type="submit">
                保存个人资料
              </NButton>
            </div>
          </NForm>

          <!-- 安全改密分隔 -->
          <div class="my-7 border-t border-line-subtle" />

          <div class="mb-5 flex items-center gap-2.5">
            <span class="inline-flex h-7 w-7 items-center justify-center rounded-lg bg-muted text-ink-secondary">
              <Shield :size="14.5" />
            </span>
            <div>
              <h3 class="text-[14.5px] font-semibold text-ink-primary">修改密码</h3>
              <p class="text-[12px] text-ink-muted">修改成功后将吊销旧会话并跳转重新登录</p>
            </div>
          </div>

          <NForm
            ref="pwdFormRef"
            :model="pwdForm"
            :rules="pwdRules"
            label-placement="top"
            :show-require-mark="false"
            @submit.prevent="handleChangePassword"
          >
            <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-3">
              <NFormItem path="oldPassword" label="当前密码">
                <NInput
                  v-model:value="pwdForm.oldPassword"
                  type="password"
                  show-password-on="click"
                  placeholder="当前密码"
                  :disabled="savingPwd"
                />
              </NFormItem>
              <NFormItem path="newPassword" label="新密码">
                <NInput
                  v-model:value="pwdForm.newPassword"
                  type="password"
                  show-password-on="click"
                  placeholder="至少 8 位"
                  :disabled="savingPwd"
                />
              </NFormItem>
              <NFormItem path="confirmPassword" label="确认新密码">
                <NInput
                  v-model:value="pwdForm.confirmPassword"
                  type="password"
                  show-password-on="click"
                  placeholder="再次输入新密码"
                  :disabled="savingPwd"
                />
              </NFormItem>
            </div>

            <div class="flex justify-end pt-1">
              <NButton type="error" secondary :loading="savingPwd" attr-type="submit">
                修改密码并重新登录
              </NButton>
            </div>
          </NForm>
        </section>
      </div>
    </div>
  </SiteLayout>
</template>
