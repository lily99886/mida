<template>
  <aside class="side">
    <router-link to="/plaza" class="side__brand">
      <span class="side__logo">觅</span>
      <span class="side__brand-text">
        <strong>觅搭</strong>
        <small>校园搭子 · 同城闲置</small>
      </span>
    </router-link>

    <nav class="side__nav">
      <template v-for="group in GROUPS" :key="group.title">
        <p class="side__group">{{ group.title }}</p>
        <router-link
          v-for="item in group.items"
          :key="item.path"
          :to="item.path"
          class="side__item"
          :class="{ 'is-active': isActive(item) }"
        >
          <span class="side__icon"><van-icon :name="item.icon" /></span>
          <span class="side__label">{{ item.label }}</span>
          <span v-if="item.tag" class="side__tag">{{ item.tag }}</span>
        </router-link>
      </template>
    </nav>

    <div class="side__foot">
      <button type="button" class="side__publish" @click="menuOpen = !menuOpen">
        <van-icon name="plus" />
        发布内容
        <van-icon name="arrow-up" class="side__publish-caret" :class="{ 'is-open': menuOpen }" />
      </button>
      <div v-if="menuOpen" class="side__menu">
        <button type="button" @click="go('/publish')">
          <van-icon name="edit" /> 发需求
        </button>
        <button type="button" @click="go('/market/publish')">
          <van-icon name="shop-o" /> 卖闲置
        </button>
        <button type="button" @click="go('/post/publish')">
          <van-icon name="notes-o" /> 发动态
        </button>
      </div>
      <div class="side__user" @click="router.push('/profile')">
        <UserAvatar :name="nickname" :size="34" />
        <div class="side__user-main">
          <strong>{{ nickname }}</strong>
          <span>{{ levelText }}</span>
        </div>
        <van-icon name="setting-o" class="side__user-set" />
      </div>
    </div>
  </aside>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import UserAvatar from './UserAvatar.vue'
import { useUserStore } from '@/stores/user'
import { AUTH_LEVEL, label as enumLabel } from '@/constants/enums'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const menuOpen = ref(false)

const GROUPS = [
  {
    title: '社区',
    items: [
      { path: '/plaza', label: '广场', icon: 'wap-home-o' },
      { path: '/feed', label: '搭子动态', icon: 'notes-o' }
    ]
  },
  {
    title: '交友',
    items: [
      { path: '/social', label: '交友中心', icon: 'friends-o', tag: '推荐' },
      { path: '/social?tab=nearby', label: '附近的人', icon: 'location-o', tab: 'nearby' },
      { path: '/social?tab=match', label: '心动滑卡', icon: 'like-o', tab: 'match' },
      { path: '/social?tab=friends', label: '我的搭子', icon: 'contact', tab: 'friends' }
    ]
  },
  {
    title: '交易',
    items: [
      { path: '/market', label: '二手集市', icon: 'shop-o' },
      { path: '/market/orders', label: '我的二手', icon: 'orders-o' },
      { path: '/wallet', label: '钱包', icon: 'gold-coin-o' }
    ]
  },
  {
    title: '我的',
    items: [
      { path: '/sessions', label: '消息', icon: 'chat-o' },
      { path: '/profile', label: '个人中心', icon: 'user-o' }
    ]
  }
]

const nickname = computed(() => userStore.nickname)
const levelText = computed(() => enumLabel(AUTH_LEVEL, userStore.authLevel, 'L1 未认证'))

function isActive(item) {
  // 交友中心与它的三个子 tab 共用 /social 路由，用 query.tab 区分高亮
  if (item.tab) {
    return route.path === '/social' && String(route.query.tab || 'nearby') === item.tab
  }
  if (item.path === '/social') {
    return route.path === '/social' && !route.query.tab
  }
  // /market 与 /market/orders 是父子关系，父级必须精确匹配，否则两个入口会同时高亮
  if (item.path === '/plaza') return route.path === '/plaza' || route.path === '/'
  if (item.path === '/market') return route.path === '/market'
  if (item.path === '/profile') return route.path.startsWith('/profile') || route.path === '/security' || route.path === '/credit'
  return route.path === item.path || route.path.startsWith(`${item.path}/`)
}

async function go(path) {
  menuOpen.value = false
  // ensureLevel：缓存等级不足时先刷一次资料，避免刚审核通过就被本地旧数据拦下
  if (path !== '/publish' && !(await userStore.ensureLevel(2))) {
    // 与页面内的发布校验保持一致：先提示再跳认证中心
    showToast('发布内容需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: path } })
    return
  }
  router.push(path)
}
</script>

<style scoped>
.side {
  position: fixed;
  top: 0;
  bottom: 0;
  left: max(0px, calc(50% - var(--mida-shell-width) / 2));
  z-index: 60;
  display: none;
  width: 232px;
  padding: 20px 14px 14px;
  background: linear-gradient(180deg, #ffffff 0%, #fbfbfd 100%);
  border-right: 1px solid rgba(31, 35, 41, 0.06);
  overflow-y: auto;
}

@media (min-width: 1024px) {
  .side {
    display: flex;
    flex-direction: column;
  }
}

.side__brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 8px 16px;
  color: var(--mida-text);
  text-decoration: none;
}

.side__logo {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  background: linear-gradient(140deg, #ff9a6c, #f4511e);
  color: #fff;
  font-size: 19px;
  font-weight: 700;
  box-shadow: 0 8px 18px rgba(244, 81, 30, 0.28);
}

.side__brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.side__brand-text strong {
  font-size: 17px;
  letter-spacing: 1px;
}

.side__brand-text small {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.side__nav {
  flex: 1;
  min-height: 0;
}

.side__group {
  margin: 14px 0 6px;
  padding-left: 12px;
  font-size: 11px;
  letter-spacing: 1.2px;
  color: #a9afb8;
}

.side__group:first-child {
  margin-top: 4px;
}

.side__item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 12px;
  margin-bottom: 2px;
  border-radius: 11px;
  color: #4e5969;
  font-size: 13.5px;
  text-decoration: none;
  transition: background 0.16s ease, color 0.16s ease;
}

.side__item:hover {
  background: #f4f5f7;
  color: var(--mida-primary-deep);
}

.side__item.is-active {
  background: linear-gradient(120deg, #fff2ea, #ffe6d8);
  color: var(--mida-primary-deep);
  font-weight: 600;
}

.side__item.is-active::before {
  content: '';
  position: absolute;
  left: -14px;
  top: 10px;
  bottom: 10px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: linear-gradient(180deg, #ff9a6c, #f4511e);
}

.side__icon {
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 8px;
  background: #f5f6f8;
  font-size: 14px;
  color: #6b7280;
  flex: none;
}

.side__item.is-active .side__icon {
  background: #fff;
  color: var(--mida-primary);
}

.side__label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.side__tag {
  flex: none;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--mida-primary);
  color: #fff;
  font-size: 10px;
  line-height: 16px;
  font-weight: 500;
}

.side__foot {
  position: relative;
  padding-top: 12px;
  border-top: 1px solid rgba(31, 35, 41, 0.06);
}

.side__publish {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  height: 40px;
  padding: 0 14px;
  border: none;
  border-radius: 12px;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  box-shadow: 0 10px 20px rgba(244, 81, 30, 0.24);
}

.side__publish-caret {
  margin-left: auto;
  font-size: 12px;
  opacity: 0.8;
  transition: transform 0.18s ease;
}

.side__publish-caret.is-open {
  transform: rotate(180deg);
}

.side__menu {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 92px;
  padding: 6px;
  border-radius: 12px;
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.07);
  box-shadow: 0 16px 36px rgba(31, 35, 41, 0.14);
  z-index: 2;
}

.side__menu button {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 36px;
  padding: 0 10px;
  border: none;
  border-radius: 9px;
  background: transparent;
  color: #303540;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}

.side__menu button:hover {
  background: var(--mida-primary-soft);
  color: var(--mida-primary-deep);
}

.side__user {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 12px;
  cursor: pointer;
}

.side__user:hover {
  background: #f4f5f7;
}

.side__user-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.side__user-main strong {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.side__user-main span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.side__user-set {
  color: #b6bcc5;
  font-size: 15px;
}
</style>
