import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { onAuthExpired } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { toastWarning } from '@/utils/feedback'
import { resolveSafeRedirect } from '@/utils/format'

/** 全站路由表定义：除登录页外所有页面均需登录后访问，未登录零内容暴露 */
const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '首页', requiresAuth: true },
  },
  {
    path: '/notes',
    name: 'notes-index',
    component: () => import('@/views/NoteView.vue'),
    meta: { title: '笔记', requiresAuth: true },
  },
  {
    path: '/notes/:slug',
    name: 'note-detail',
    component: () => import('@/views/NoteView.vue'),
    meta: { title: '笔记', requiresAuth: true },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '账号登录', guestOnly: true },
  },
  {
    path: '/init-account',
    name: 'init-account',
    component: () => import('@/views/InitialSetupView.vue'),
    meta: { title: '初始化管理员账号', requiresAuth: true },
  },
  {
    path: '/admin',
    redirect: '/admin/notes',
  },
  {
    path: '/admin/notes',
    name: 'admin-notes-index',
    component: () => import('@/views/admin/AdminNotesView.vue'),
    meta: { title: '文档管理 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/admin/notes/:slug',
    name: 'admin-note-detail',
    component: () => import('@/views/admin/AdminNotesView.vue'),
    meta: { title: '文档管理 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/admin/recycle',
    name: 'admin-recycle',
    component: () => import('@/views/RecycleView.vue'),
    meta: { title: '回收站 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/admin/ai',
    name: 'admin-ai',
    component: () => import('@/views/admin/AdminAiView.vue'),
    meta: { title: 'AI 与知识库 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/admin/ai-policy',
    name: 'admin-ai-policy',
    component: () => import('@/views/admin/AdminAiPolicyView.vue'),
    meta: { title: '策略与限流 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/admin/settings',
    name: 'admin-settings',
    component: () => import('@/views/SettingsView.vue'),
    meta: { title: '站点与设置 · 管理后台', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/recycle',
    redirect: '/admin/recycle',
  },
  {
    path: '/settings',
    redirect: '/admin/settings',
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面未找到', requiresAuth: true },
  },
]

/** 全局 Vue Router 实例（History 模式与滚动恢复策略） */
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  /**
   * 路由切换时的滚动位置控制：优先恢复浏览器历史位置或平滑跳转锚点，切换编辑态时保持原位置。
   *
   * @param to 目标路由
   * @param from 来源路由
   * @param savedPosition 浏览器保存的历史滚动坐标
   * @returns 目标滚动行为配置
   */
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash) return { el: to.hash, behavior: 'smooth' }
    if (to.path === from.path && to.query.edit !== from.query.edit) {
      return false
    }
    return { top: 0 }
  },
})

/** 全局前置守卫：初始化站长登录态，并控制受保护页与仅访客页的访问重定向 */
router.beforeEach(async (to) => {
  const authStore = useAuthStore()

  if ((authStore.accessToken || authStore.refreshToken) && !authStore.initialized) {
    await authStore.fetchMe()
  }

  if (to.meta.requiresAuth && !authStore.isAuthenticated) {
    const query = to.fullPath && to.fullPath !== '/' ? { redirect: to.fullPath } : undefined
    return {
      name: 'login',
      query,
    }
  }

  if (authStore.mustChangeCredentials) {
    if (to.name !== 'init-account') {
      const redirect = to.name !== 'login' && to.fullPath ? to.fullPath : undefined
      return {
        name: 'init-account',
        query: redirect ? { redirect } : undefined,
      }
    }
    return true
  }

  if (to.name === 'init-account') {
    return { path: '/notes' }
  }

  if (to.meta.requiresAdmin && !authStore.isAdmin) {
    toastWarning('仅管理员可访问管理后台')
    return { path: '/' }
  }

  if (to.meta.guestOnly && authStore.isAuthenticated) {
    return resolveSafeRedirect(to.query.redirect, '/')
  }

  return true
})

/** 当会话刷新令牌彻底失效时，立即清理本地状态并强制返回登录页 */
onAuthExpired(() => {
  const authStore = useAuthStore()
  const siteStore = useSiteStore()
  authStore.clearSession()
  siteStore.clearTopSections()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    const query =
      current.fullPath && current.fullPath !== '/' ? { redirect: current.fullPath } : undefined
    void router.replace({ name: 'login', query })
  }
})

/** 全局后置钩子：根据当前路由与站点名称动态同步浏览器标签页标题 */
router.afterEach((to) => {
  const siteStore = useSiteStore()
  const siteTitle = siteStore.site.title || '知阁'
  const pageTitle = typeof to.meta.title === 'string' ? to.meta.title : ''
  if (to.name === 'home') {
    document.title = `${siteTitle} · 个人笔记与技术博客`
  } else if (to.name === 'note-detail' || to.name === 'admin-note-detail') {
    document.title = siteTitle
  } else {
    document.title = pageTitle ? `${pageTitle} · ${siteTitle}` : siteTitle
  }
})

export default router
