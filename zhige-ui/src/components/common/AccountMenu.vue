<script setup lang="ts">
import { computed, h, ref, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { NDropdown, type DropdownOption } from 'naive-ui'
import {
  FilePlus2,
  LogOut,
  Settings,
  Trash2,
  User,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { createNoteNode } from '@/api/notes'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastError, toastSuccess } from '@/utils/feedback'
import { getAvatarInitial } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const creating = ref(false)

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

function renderIcon(icon: Component) {
  return () => h(icon, { size: 15, strokeWidth: 1.85 })
}

const dropdownOptions = computed<DropdownOption[]>(() => [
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
            authStore.user?.email || authStore.user?.username || '站点管理员',
          ),
        ],
      ),
  },
  {
    label: '新建笔记',
    key: 'new-note',
    icon: renderIcon(FilePlus2),
    disabled: creating.value,
  },
  {
    label: '回收站',
    key: 'recycle',
    icon: renderIcon(Trash2),
  },
  {
    label: '站点与账号设置',
    key: 'settings',
    icon: renderIcon(Settings),
  },
  {
    type: 'divider',
    key: 'divider-1',
  },
  {
    label: '退出登录',
    key: 'logout',
    icon: renderIcon(LogOut),
  },
])

async function handleNewNote(): Promise<void> {
  if (creating.value) return
  creating.value = true
  try {
    const created = await createNoteNode({
      nodeType: 'DOC',
      title: '未命名笔记',
      visibility: 'PUBLIC',
    })
    toastSuccess('已创建新笔记')
    await router.push({
      path: `/notes/${encodeURIComponent(created.slug)}`,
      query: { edit: '1', _r: String(Date.now()) },
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '新建笔记失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

async function handleSelect(key: string): Promise<void> {
  if (key === 'new-note') {
    await handleNewNote()
  } else if (key === 'recycle') {
    await router.push('/recycle')
  } else if (key === 'settings') {
    await router.push('/settings')
  } else if (key === 'logout') {
    await authStore.logout()
    toastSuccess('已退出登录')
    if (route.meta.requiresAuth) {
      await router.push('/')
    }
  }
}
</script>

<template>
  <RouterLink
    v-if="!authStore.isAuthenticated"
    :to="loginTarget"
    class="account-avatar-btn"
    title="站长登录"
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
  width: 32px;
  height: 32px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  cursor: pointer;
  overflow: hidden;
  flex-shrink: 0;
  transition: border-color 140ms var(--zg-ease), background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease), box-shadow 140ms var(--zg-ease);
}

.account-avatar-btn:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.account-avatar-btn.is-logged-in {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.account-avatar-btn.is-logged-in:hover {
  border-color: var(--zg-accent);
  box-shadow: 0 0 0 3px var(--zg-accent-soft);
}
</style>
