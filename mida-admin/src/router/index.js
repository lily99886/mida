import { createRouter, createWebHistory } from 'vue-router'
import { getToken } from '@/utils/auth'
import AdminLayout from '@/layout/AdminLayout.vue'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/Login.vue'),
    meta: { public: true, title: '管理员登录' }
  },
  {
    path: '/',
    component: AdminLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/Dashboard.vue'),
        meta: { title: '工作台' }
      },
      {
        path: 'auth-review',
        name: 'authReview',
        component: () => import('@/views/AuthReview.vue'),
        meta: { title: '认证审核' }
      },
      {
        path: 'goods-review',
        name: 'goodsReview',
        component: () => import('@/views/GoodsReview.vue'),
        meta: { title: '闲置审核' }
      },
      {
        path: 'content-review',
        name: 'contentReview',
        component: () => import('@/views/ContentReview.vue'),
        meta: { title: '内容审核' }
      },
      {
        path: 'demand-review',
        name: 'demandReview',
        component: () => import('@/views/DemandReview.vue'),
        meta: { title: '需求审核' }
      },
      {
        path: 'reports',
        name: 'reports',
        component: () => import('@/views/Reports.vue'),
        meta: { title: '举报工单' }
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/views/Users.vue'),
        meta: { title: '用户处置' }
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/views/Settings.vue'),
        meta: { title: '运营配置' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  document.title = `${to.meta?.title || '管理后台'} · 觅搭`
  if (to.meta?.public) return true
  if (!getToken()) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  return true
})

export default router
