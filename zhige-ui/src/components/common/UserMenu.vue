<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ChevronDown,
  LayoutDashboard,
  LogOut,
  Settings,
  ShieldCheck,
  User,
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { toastSuccess } from '@/utils/feedback'
import { getAvatarInitial } from '@/utils/format'

const authStore = useAuthStore()
const router = useRouter()
const route = useRoute()

const menuOpen = ref(false)
const avatarLoadFailed = ref(false)
const rootRef = ref<HTMLElement | null>(null)

const displayName = computed(() => authStore.user?.nickname || authStore.user?.username || '用户')
const avatarUrl = computed(() => authStore.user?.avatarUrl?.trim() || '')
const showImageAvatar = computed(() => Boolean(avatarUrl.value && !avatarLoadFailed.value))

watch(avatarUrl, () => {
  avatarLoadFailed.value = false
})

function closeMenu(): void {
  menuOpen.value = false
}

function handleDocumentClick(event: MouseEvent): void {
  if (!menuOpen.value || !rootRef.value) return
  if (!rootRef.value.contains(event.target as Node)) {
    menuOpen.value = false
  }
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && menuOpen.value) {
    menuOpen.value = false
  }
}

async function handleLogout(): Promise<void> {
  closeMenu()
  await authStore.logout()
  toastSuccess('已退出登录')
  if (route.meta.requiresAuth) {
    await router.push('/')
  }
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick)
  document.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick)
  document.removeEventListener('keydown', handleKeydown)
})
</script>

<template>
  <div v-if="authStore.user" ref="rootRef" class="relative inline-flex">
    <button
      type="button"
      class="user-trigger"
      :aria-expanded="menuOpen"
      aria-label="用户菜单"
      @click="menuOpen = !menuOpen"
    >
      <span class="user-avatar">
        <img
          v-if="showImageAvatar"
          :src="avatarUrl"
          :alt="displayName"
          class="h-full w-full object-cover"
          @error="avatarLoadFailed = true"
        />
        <span v-else>{{ getAvatarInitial(displayName) }}</span>
      </span>
      <span class="hidden max-w-[104px] truncate text-[13px] font-medium text-ink-primary sm:inline">
        {{ displayName }}
      </span>
      <ChevronDown
        :size="13"
        class="hidden text-ink-faint transition-transform duration-150 sm:inline"
        :class="{ 'rotate-180': menuOpen }"
      />
    </button>

    <Transition name="user-pop">
      <div v-if="menuOpen" class="user-menu" role="menu">
        <div class="user-menu-header">
          <div class="flex items-center justify-between gap-2">
            <span class="truncate text-[13.5px] font-semibold text-ink-primary">
              {{ displayName }}
            </span>
            <span
              v-if="authStore.isAdmin"
              class="shrink-0 rounded-full bg-accent-soft px-1.5 py-0.5 text-[10px] font-semibold tracking-wide text-accent-text"
            >
              ADMIN
            </span>
          </div>
          <p class="mt-0.5 truncate font-mono text-[11.5px] text-ink-faint">
            @{{ authStore.user.username }}
          </p>
        </div>

        <div class="my-1 h-px bg-line-subtle" />

        <RouterLink to="/workspace" class="user-menu-item" role="menuitem" @click="closeMenu">
          <LayoutDashboard :size="15" :stroke-width="1.85" />
          <span>我的工作台</span>
        </RouterLink>
        <RouterLink
          :to="`/@${authStore.user.username}`"
          class="user-menu-item"
          role="menuitem"
          @click="closeMenu"
        >
          <User :size="15" :stroke-width="1.85" />
          <span>个人主页</span>
        </RouterLink>
        <RouterLink
          to="/workspace/settings"
          class="user-menu-item"
          role="menuitem"
          @click="closeMenu"
        >
          <Settings :size="15" :stroke-width="1.85" />
          <span>账号设置</span>
        </RouterLink>
        <RouterLink
          v-if="authStore.isAdmin"
          to="/admin"
          class="user-menu-item"
          role="menuitem"
          @click="closeMenu"
        >
          <ShieldCheck :size="15" :stroke-width="1.85" />
          <span>管理后台</span>
        </RouterLink>

        <div class="my-1 h-px bg-line-subtle" />

        <button
          type="button"
          class="user-menu-item is-danger"
          role="menuitem"
          @click="handleLogout"
        >
          <LogOut :size="15" :stroke-width="1.85" />
          <span>退出登录</span>
        </button>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 2px 8px 2px 3px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.user-trigger:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-strong);
}

.user-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 999px;
  overflow: hidden;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 12px;
  font-weight: 600;
  flex-shrink: 0;
}

.user-menu {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 60;
  width: 212px;
  padding: 6px;
  border-radius: var(--zg-radius-lg);
  background-color: var(--zg-bg-elevated);
  border: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

.user-menu-header {
  padding: 6px 9px 7px;
}

.user-menu-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  padding: 7px 9px;
  border-radius: var(--zg-radius-md);
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 13px;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.user-menu-item:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.user-menu-item.is-danger:hover {
  background-color: var(--zg-status-err-bg);
  color: var(--zg-status-err);
}

.user-pop-enter-active,
.user-pop-leave-active {
  transition: opacity 140ms var(--zg-ease), transform 140ms var(--zg-ease);
  transform-origin: top right;
}

.user-pop-enter-from,
.user-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(0.97);
}
</style>
