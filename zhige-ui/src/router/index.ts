import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { toastWarning } from '@/utils/feedback'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    requiresAuth?: boolean
    requiresAdmin?: boolean
    guestOnly?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  // 发现广场与个人主页
  {
    path: '/',
    name: 'plaza-home',
    component: () => import('@/views/plaza/PlazaHomeView.vue'),
    meta: { title: '发现广场' },
  },
  {
    path: '/@:username',
    name: 'user-profile',
    component: () => import('@/views/plaza/UserProfileView.vue'),
    meta: { title: '作者主页' },
  },

  // 认证
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/LoginView.vue'),
    meta: { title: '登录', guestOnly: true },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/auth/RegisterView.vue'),
    meta: { title: '注册账号', guestOnly: true },
  },

  // 知识库阅读端（现代 VuePress 三栏骨架）
  {
    path: '/@:username/:bookSlug',
    name: 'reader-book',
    component: () => import('@/views/reader/ReaderView.vue'),
    meta: { title: '知识库阅读' },
  },
  {
    path: '/@:username/:bookSlug/:docSlug',
    name: 'reader-doc',
    component: () => import('@/views/reader/ReaderView.vue'),
    meta: { title: '文档阅读' },
  },

  // 个人工作台
  {
    path: '/workspace',
    name: 'workspace-home',
    component: () => import('@/views/workspace/WorkspaceHomeView.vue'),
    meta: { title: '个人工作台', requiresAuth: true },
  },
  {
    path: '/workspace/starred',
    name: 'workspace-starred',
    component: () => import('@/views/workspace/StarredBooksView.vue'),
    meta: { title: '我的收藏', requiresAuth: true },
  },
  {
    path: '/workspace/recycle',
    name: 'workspace-recycle',
    component: () => import('@/views/workspace/RecycleBinView.vue'),
    meta: { title: '回收站', requiresAuth: true },
  },
  {
    path: '/workspace/settings',
    name: 'workspace-settings',
    component: () => import('@/views/workspace/SettingsView.vue'),
    meta: { title: '账号设置', requiresAuth: true },
  },
  {
    path: '/workspace/books/:bookId',
    name: 'workspace-book',
    component: () => import('@/views/workspace/BookManageView.vue'),
    meta: { title: '知识库管理', requiresAuth: true },
  },
  {
    path: '/workspace/books/:bookId/docs/:docId/edit',
    name: 'doc-editor',
    component: () => import('@/views/editor/DocEditorView.vue'),
    meta: { title: '文档编辑器', requiresAuth: true },
  },

  // 超管后台
  {
    path: '/admin',
    name: 'admin',
    component: () => import('@/views/admin/AdminView.vue'),
    meta: { title: '平台治理后台', requiresAuth: true, requiresAdmin: true },
  },

  // 404 兜底
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/plaza/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior(to, _from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash) {
      return { el: to.hash, top: 80, behavior: 'smooth' }
    }
    return { top: 0 }
  },
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore()
  const needsSessionCheck =
    Boolean(to.meta.requiresAuth || to.meta.requiresAdmin || to.meta.guestOnly) &&
    Boolean(authStore.accessToken || authStore.refreshToken)

  if (needsSessionCheck && !authStore.initialized) {
    await authStore.fetchMe()
  }

  if (to.meta.requiresAuth && !authStore.isAuthenticated) {
    return {
      name: 'login',
      query: { redirect: to.fullPath },
    }
  }

  if (to.meta.requiresAdmin && !authStore.isAdmin) {
    toastWarning('仅平台管理员可访问治理后台')
    return { name: 'plaza-home' }
  }

  if (to.meta.guestOnly && authStore.isAuthenticated) {
    return { name: 'workspace-home' }
  }

  return true
})

router.afterEach((to) => {
  const pageTitle = to.meta.title
  document.title = pageTitle ? `${pageTitle} · 知阁` : '知阁 · 现代云端知识库平台'
})

export default router
