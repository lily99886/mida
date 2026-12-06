import { createRouter, createWebHashHistory } from 'vue-router'
import { showToast } from 'vant'
import { hasToken } from '@/utils/token'
import { useUserStore } from '@/stores/user'

const routes = [
  { path: '/', redirect: '/plaza' },
  // 登录页是独立落地页：不带左侧导航（bare），也不做登录态拦截（public）
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { public: true, bare: true } },
  { path: '/plaza', name: 'plaza', component: () => import('@/views/Plaza.vue'), meta: { level: 1 } },
  // 交友中心：附近的人 / 心动滑卡 / 我的搭子 三个入口聚合在一页
  // 与 /nearby、/friends 一致需要 L2（看名片/加搭子受实名等级约束）
  { path: '/social', name: 'social', component: () => import('@/views/Social.vue'), meta: { level: 2 } },
  { path: '/feed', name: 'feed', component: () => import('@/views/Feed.vue'), meta: { level: 1 } },
  { path: '/post/publish', name: 'postPublish', component: () => import('@/views/PostPublish.vue'), meta: { level: 2 } },
  { path: '/post/:id', name: 'postDetail', component: () => import('@/views/PostDetail.vue'), meta: { level: 1 } },
  { path: '/user/:id', name: 'userHomepage', component: () => import('@/views/UserHomepage.vue'), meta: { level: 1 } },
  { path: '/split/:id?', name: 'splitOrder', component: () => import('@/views/SplitOrder.vue'), meta: { level: 2 } },
  { path: '/value-added', name: 'valueAdded', component: () => import('@/views/ValueAdded.vue'), meta: { level: 2 } },
  { path: '/demand/:id', name: 'demandDetail', component: () => import('@/views/DemandDetail.vue'), meta: { level: 1 } },
  { path: '/publish', name: 'publish', component: () => import('@/views/DemandPublish.vue'), meta: { level: 2 } },
  { path: '/nearby', name: 'nearby', component: () => import('@/views/Nearby.vue'), meta: { level: 2 } },
  { path: '/swipe', name: 'swipe', component: () => import('@/views/Swipe.vue'), meta: { level: 2 } },
  { path: '/sessions', name: 'sessions', component: () => import('@/views/SessionList.vue'), meta: { level: 1 } },
  { path: '/sessions/create-group', name: 'createGroup', component: () => import('@/views/CreateGroup.vue'), meta: { level: 2 } },
  { path: '/friends', name: 'friends', component: () => import('@/views/Friends.vue'), meta: { level: 2 } },
  { path: '/friends/add', name: 'friendAdd', component: () => import('@/views/FriendAdd.vue'), meta: { level: 2 } },
  { path: '/chat/:id', name: 'chat', component: () => import('@/views/ChatRoom.vue'), meta: { level: 2 } },
  { path: '/wallet', name: 'wallet', component: () => import('@/views/Wallet.vue'), meta: { level: 2 } },
  { path: '/transfer', name: 'transfer', component: () => import('@/views/TransferCreate.vue'), meta: { level: 2 } },
  { path: '/transfers', name: 'transfers', component: () => import('@/views/TransferList.vue'), meta: { level: 2 } },
  { path: '/market', name: 'market', component: () => import('@/views/Market.vue'), meta: { level: 1 } },
  { path: '/market/orders', name: 'marketOrders', component: () => import('@/views/MarketOrders.vue'), meta: { level: 1 } },
  { path: '/market/publish', name: 'marketPublish', component: () => import('@/views/MarketPublish.vue'), meta: { level: 2 } },
  { path: '/market/:id', name: 'marketDetail', component: () => import('@/views/MarketDetail.vue'), meta: { level: 1 } },
  { path: '/membership', name: 'membership', component: () => import('@/views/MembershipCenter.vue'), meta: { level: 1 } },
  { path: '/auth', name: 'authCenter', component: () => import('@/views/AuthCenter.vue'), meta: { level: 1 } },
  { path: '/profile', name: 'profile', component: () => import('@/views/Profile.vue'), meta: { level: 1 } },
  { path: '/profile/edit', name: 'profileEdit', component: () => import('@/views/ProfileEdit.vue'), meta: { level: 1 } },
  { path: '/security', name: 'security', component: () => import('@/views/Security.vue'), meta: { level: 1 } },
  { path: '/my/applications', name: 'myApplications', component: () => import('@/views/MyApplications.vue'), meta: { level: 1 } },
  { path: '/credit', name: 'credit', component: () => import('@/views/CreditReport.vue'), meta: { level: 1 } },
  { path: '/:pathMatch(.*)*', redirect: '/plaza' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach(async (to) => {
  if (to.meta.public) return true
  if (!hasToken()) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  const requiredLevel = Number(to.meta.level || 1)
  const userStore = useUserStore()
  // 首次进入必须先拿到 profile（昵称、等级都靠它）；之后 ensureLevel 只在等级不足时再刷一次
  if (!userStore.loaded) {
    try {
      await userStore.fetchProfile()
    } catch (e) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
  }
  // 缓存等级不足时强制刷新一次再判：否则管理员刚审核通过、profile 还停在审核前，
  // 进 /market/publish 会被误拦回认证中心。
  if (!(await userStore.ensureLevel(requiredLevel))) {
    showToast('认证等级不足，请先完成认证')
    return { name: 'authCenter', query: { from: to.fullPath } }
  }
  return true
})

export default router
