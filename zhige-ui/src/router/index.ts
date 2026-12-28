import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'

/** 全站路由表定义，覆盖首页、阅读页、登录页、回收站、设置页与兜底 404 页 */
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
    path: '/init-account',
    name: 'init-account',
    component: () => import('@/views/InitialSetupView.vue'),
    meta: { title: '初始化管理员账号', requiresAuth: true },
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
    return {
      name: 'login',
      query: { redirect: to.fullPath },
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

  if (to.meta.guestOnly && authStore.isAuthenticated) {
    return { path: '/notes' }
  }

  return true
})

/** 全局后置钩子：根据当前路由与站点名称动态同步浏览器标签页标题 */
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
