import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '首页' },
  },
  {
    path: '/notes',
    name: 'notes-index',
    component: () => import('@/views/NoteView.vue'),
    meta: { title: '笔记' },
  },
  {
    path: '/notes/:slug',
    name: 'note-detail',
    component: () => import('@/views/NoteView.vue'),
    meta: { title: '笔记' },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '站长登录', guestOnly: true },
  },
  {
    path: '/recycle',
    name: 'recycle',
    component: () => import('@/views/RecycleView.vue'),
    meta: { title: '回收站', requiresAuth: true },
  },
  {
    path: '/settings',
    name: 'settings',
    component: () => import('@/views/SettingsView.vue'),
    meta: { title: '站点与账号设置', requiresAuth: true },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面未找到' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash) return { el: to.hash, behavior: 'smooth' }
    if (to.path === from.path && to.query.edit !== from.query.edit) {
      return false
    }
    return { top: 0 }
  },
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore()

  if ((authStore.accessToken || authStore.refreshToken) && !authStore.initialized) {
    await authStore.fetchMe()
  }

  if (to.meta.requiresAuth && !authStore.isAuthenticated) {
    return {
      name: 'login',
      query: { redirect: to.fullPath },
    }
  }

  if (to.meta.guestOnly && authStore.isAuthenticated) {
    return { path: '/notes' }
  }

  return true
})

router.afterEach((to) => {
  const siteStore = useSiteStore()
  const siteTitle = siteStore.site.title || '知阁'
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : ''
  if (to.name === 'home') {
    document.title = `${siteTitle} · 个人笔记与技术博客`
  } else if (to.name === 'note-detail') {
    document.title = siteTitle
  } else {
    document.title = pageTitle ? `${pageTitle} · ${siteTitle}` : siteTitle
  }
})

export default router
