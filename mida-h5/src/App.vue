<template>
  <div class="app-shell" :class="{ 'app-shell--bare': bareLayout }">
    <!-- 演示数据版（VITE_MOCK=true）里所有会话/好友/余额都是本地假数据，
         加个角标免得把 mock 的现象当成后端 bug 排查。真后端版（5174）不会出现。 -->
    <div v-if="mockMode" class="app-shell__mock-badge" title="当前是本地演示数据，不连接后端">
      演示数据
    </div>
    <!-- 登录这类公开落地页（meta.bare）不挂左侧导航，整页只有一个登录框 -->
    <AppSidebar v-if="!bareLayout" />
    <div class="app-shell__main">
      <!-- 以 path 作为 key：/demand/A → /demand/B 这种同组件不同参数时强制重建，
           否则页面会把 A 的内容留在屏幕上（详情的 id 是 setup 时读一次，不会跟着路由变） -->
      <router-view :key="$route.path" />
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AppSidebar from '@/components/AppSidebar.vue'

const mockMode = String(import.meta.env.VITE_MOCK).toLowerCase() === 'true'
const route = useRoute()
const bareLayout = computed(() => Boolean(route.meta?.bare))
</script>

<style scoped>
.app-shell__mock-badge {
  position: fixed;
  top: 8px;
  right: 8px;
  z-index: 3000;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 18px;
  color: #7a4b00;
  background: rgba(255, 190, 60, 0.92);
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.12);
  pointer-events: none;
}
.app-shell {
  min-height: 100vh;
  max-width: var(--mida-shell-width);
  margin: 0 auto;
  background: var(--mida-bg);
  position: relative;
}

.app-shell__main {
  min-height: 100vh;
}

/* 桌面端：左侧固定导航，正文让出导航宽度；移动端保持原有单列布局 */
@media (min-width: 1024px) {
  .app-shell {
    padding-left: 232px;
  }
}

@media (min-width: 760px) and (max-width: 1023px) {
  .app-shell {
    box-shadow: 0 0 0 1px rgba(31, 35, 41, 0.05), 0 24px 70px rgba(31, 35, 41, 0.13);
  }
}

/* 无导航布局（登录页）：不预留 232px 侧栏宽度，内容铺满并居中 */
.app-shell--bare,
.app-shell--bare.app-shell {
  padding-left: 0;
}
</style>
