<script setup lang="ts">
/**
 * 门户顶栏账户头像与操作菜单组件。
 * 未登录时渲染登录入口链接；已登录后管理员展示「进入管理后台」与「退出登录」，普通登录用户仅展示个人身份与「退出登录」。
 */
import { computed, h, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NDropdown, type DropdownOption } from 'naive-ui'
import { LayoutDashboard, LogOut, User } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastSuccess } from '@/utils/feedback'
import { getAvatarInitial } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const displayName = computed(
  () => authStore.user?.nickname || authStore.user?.username || siteStore.site.ownerNickname || '站长',
)
const avatarUrl = computed(() => authStore.user?.avatarUrl || '')
const avatarInitial = computed(() => getAvatarInitial(displayName.value))

const loginTarget = computed(() => {
  if (route.path === '/login') {
    return '/login'
  }
  return {
    path: '/login',
    query: { redirect: route.fullPath },
  }
})

/**
 * 为下拉菜单项生成统一的 Lucide 图标渲染函数。
 *
 * @param icon 需要渲染的图标组件
 * @returns 返回供 Naive UI 下拉菜单调用的渲染函数
 */
function renderIcon(icon: Component) {
  return () => h(icon, { size: 15, strokeWidth: 1.85 })
}

const dropdownOptions = computed<DropdownOption[]>(() => {
  const options: DropdownOption[] = [
    {
      key: 'header',
      type: 'render',
      render: () =>
        h(
          'div',
          {
            style: {
              padding: '8px 12px',
              minWidth: '188px',
              borderBottom: '1px solid var(--zg-border-subtle)',
              marginBottom: '4px',
            },
          },
          [
            h(
              'div',
              {
                style: {
                  fontSize: '13px',
                  fontWeight: '600',
                  color: 'var(--zg-text-primary)',
                  lineHeight: '1.35',
                },
              },
              displayName.value,
            ),
            h(
              'div',
              {
                style: {
                  fontSize: '11.5px',
                  color: 'var(--zg-text-faint)',
                  lineHeight: '1.4',
                  fontFamily: 'var(--zg-font-mono)',
                  marginTop: '1px',
                },
              },
              authStore.user?.email || authStore.user?.username || (authStore.isAdmin ? '站点管理员' : '已登录读者'),
            ),
          ],
        ),
    },
  ]

  if (authStore.isAdmin) {
    options.push(
      {
        label: '进入管理后台',
        key: 'admin',
        icon: renderIcon(LayoutDashboard),
      },
      {
        type: 'divider',
        key: 'divider-1',
      },
    )
  }

  options.push({
    label: '退出登录',
    key: 'logout',
    icon: renderIcon(LogOut),
  })

  return options
})

/**
 * 处理账户下拉菜单选项点击事件。
 *
 * @param key 被选中的菜单项唯一标识
 * @returns 异步处理完成后的 Promise
 */
async function handleSelect(key: string): Promise<void> {
  if (key === 'admin') {
    await router.push('/admin/notes')
  } else if (key === 'logout') {
    await authStore.logout()
    siteStore.clearTopSections()
    toastSuccess('已退出登录')
    await router.replace('/login')
  }
}
</script>

<template>
  <RouterLink
    v-if="!authStore.isAuthenticated"
    :to="loginTarget"
    class="account-avatar-btn"
    title="登录"
    aria-label="账户登录"
  >
    <User :size="15" :stroke-width="1.9" />
  </RouterLink>

  <NDropdown
    v-else
    trigger="click"
    placement="bottom-end"
    :options="dropdownOptions"
    @select="handleSelect"
  >
    <button
      type="button"
      class="account-avatar-btn is-logged-in"
      :title="`${displayName}（账户菜单）`"
      :aria-label="`${displayName} 账户菜单`"
    >
      <img
        v-if="avatarUrl"
        :src="avatarUrl"
        :alt="displayName"
        class="h-full w-full rounded-full object-cover"
      />
      <span v-else class="text-[12.5px] font-semibold leading-none">
        {{ avatarInitial }}
      </span>
    </button>
  </NDropdown>
</template>

<style scoped>
.account-avatar-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  cursor: pointer;
  overflow: hidden;
  flex-shrink: 0;
  box-shadow: var(--zg-specular-top);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.account-avatar-btn:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
  transform: translateY(-0.5px);
}

.account-avatar-btn:focus-visible {
  outline: 2px solid var(--zg-accent-border);
  outline-offset: 1px;
}

.account-avatar-btn.is-logged-in {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.account-avatar-btn.is-logged-in:hover {
  border-color: var(--zg-accent);
  box-shadow: 0 0 0 3px var(--zg-accent-soft);
  transform: translateY(-0.5px);
}
</style>
