<template>
  <div class="page home">
    <van-nav-bar title="广场" fixed placeholder>
      <template #left>
        <span class="home__auth" @click="router.push('/auth')">
          <van-icon name="shield-o" />
          {{ levelText }}
        </span>
      </template>
      <template #right>
        <span class="home__nav-link" @click="router.push('/feed')">
          <van-icon name="notes-o" />
          动态
        </span>
      </template>
    </van-nav-bar>

    <header class="home__hero">
      <div class="home__hello">
        <p class="home__eyebrow">
          <van-icon name="location-o" />
          {{ cityLabel }} · 校园搭子
        </p>
        <h1>嗨，{{ nickname }}，今天想找点什么？</h1>
        <p class="home__sub">找搭子、逛闲置、发需求——同城见面前，先在这里打个招呼。</p>
      </div>
      <div class="home__actions">
        <button type="button" class="home__btn home__btn--primary" @click="onPublish">
          <van-icon name="edit" />
          发需求
        </button>
        <button type="button" class="home__btn" @click="router.push('/social')">
          <van-icon name="friends-o" />
          找搭子
        </button>
        <button type="button" class="home__btn" @click="goMarketPublish">
          <van-icon name="shop-o" />
          卖闲置
        </button>
      </div>
    </header>

    <div class="home__entries">
      <article class="entry entry--social" @click="router.push('/social')">
        <div class="entry__icon"><van-icon name="friends-o" /></div>
        <div class="entry__body">
          <h2>交友中心</h2>
          <p>附近的人 · 心动滑卡 · 我的搭子</p>
          <div class="entry__chips">
            <span>同城匹配</span>
            <span>实名可聊</span>
            <span>距离模糊</span>
          </div>
        </div>
        <van-icon name="arrow" class="entry__go" />
      </article>
      <article class="entry entry--market" @click="router.push('/market')">
        <div class="entry__icon"><van-icon name="shop-o" /></div>
        <div class="entry__body">
          <h2>二手集市</h2>
          <p>教材 · 数码 · 生活 · 运动装备</p>
          <div class="entry__chips">
            <span>同校面交</span>
            <span>担保交易</span>
            <span>{{
              freshGoods.length ? `在售 ${freshGoods.length}+ 件` : '随时上新'
            }}</span>
          </div>
        </div>
        <van-icon name="arrow" class="entry__go" />
      </article>
    </div>

    <div class="home__body">
      <main class="home__main">
        <div class="home__toolbar">
          <div class="home__toolbar-row">
            <button type="button" class="home__city" @click="cityPicker = true">
              <van-icon name="location-o" />
              <span>{{ cityLabel }}</span>
              <van-icon name="arrow-down" class="home__caret" />
            </button>
            <div class="home__seg">
              <button
                type="button"
                :class="{ 'is-active': !isMarket && !isGroup }"
                @click="switchMode('demand')"
              >
                需求广场
              </button>
              <button
                type="button"
                :class="{ 'is-active': isGroup }"
                @click="switchMode('group')"
              >
                拼单团购
              </button>
              <button
                type="button"
                :class="{ 'is-active': isMarket }"
                @click="switchMode('market')"
              >
                二手闲置
              </button>
            </div>
            <button type="button" class="home__refresh" @click="refreshCurrent">
              <van-icon name="replay" />
              <span class="home__refresh-text">刷新</span>
            </button>
          </div>

          <div v-if="!isMarket" class="home__types">
            <button
              type="button"
              class="home__type"
              :class="{ 'home__type--active': !activityType }"
              @click="clearType"
            >
              全部
            </button>
            <button
              v-for="type in types"
              :key="type"
              type="button"
              class="home__type"
              :class="{ 'home__type--active': activityType === type }"
              @click="toggleType(type)"
            >
              <van-icon :name="typeMeta(type).icon" />
              {{ type }}
            </button>
          </div>
          <div v-else class="home__market-tip">
            <span class="muted">同城面交 · 支持关键词与分类筛选</span>
            <button type="button" class="home__more-link" @click="router.push('/market')">
              进入二手集市
              <van-icon name="arrow" />
            </button>
          </div>
        </div>

        <div class="home__list">
          <CursorList
            v-if="isMarket"
            ref="marketListRef"
            :fetcher="fetchMarketPage"
            row-key="itemId"
            :columns="3"
            empty-text="这个城市还没有在售的闲置"
          >
            <template #item="{ item }">
              <div class="card goods-card" @click="router.push(`/market/${item.itemId}`)">
                <div class="goods-card__cover" :style="{ background: themeOf(item.category).background }">
                  <img v-if="item.imageUrl" :src="item.imageUrl" :alt="item.title" />
                  <van-icon v-else :name="themeOf(item.category).icon" :style="{ color: themeOf(item.category).color }" />
                  <span class="goods-card__condition">{{ item.condition }}</span>
                </div>
                <div class="goods-card__title">{{ item.title }}</div>
                <div class="goods-card__foot">
                  <span class="goods-card__price">￥{{ item.price }}</span>
                  <span class="muted">{{ item.category || '闲置' }}</span>
                </div>
              </div>
            </template>
          </CursorList>

          <CursorList
            v-else-if="isGroup"
            ref="groupListRef"
            :fetcher="fetchJoinablePage"
            row-key="demandId"
            :columns="2"
            empty-text="暂时没有可参与的拼单，换个城市或类型看看"
          >
            <template #item="{ item }">
              <div class="card demand-card group-card" @click="router.push(`/demand/${item.demandId}`)">
                <div class="demand-card__head">
                  <div
                    class="demand-card__icon"
                    :style="{ background: typeMeta(item.activityType).background, color: typeMeta(item.activityType).color }"
                  >
                    <van-icon :name="typeMeta(item.activityType).icon" />
                  </div>
                  <div class="demand-card__title">{{ item.title }}</div>
                </div>
                <div class="demand-card__tags">
                  <van-tag color="#7a4bcf" plain>{{ item.activityType || '拼单' }}</van-tag>
                  <van-tag v-if="remainOf(item) <= 1" type="warning" plain>仅剩 {{ remainOf(item) }} 个名额</van-tag>
                </div>
                <van-progress
                  :percentage="percentOf(item)"
                  :show-pivot="false"
                  stroke-width="6"
                  color="#ff7a45"
                  class="group-card__bar"
                />
                <div class="demand-card__meta">
                  <span>已拼 {{ item.joinedCount ?? 1 }}/{{ item.needCount }} 人</span>
                  <span>还差 {{ remainOf(item) }} 人成团</span>
                </div>
                <div class="demand-card__place">
                  <van-icon name="location-o" />
                  <span>{{ item.locationName || '地点待定' }}</span>
                </div>
                <div class="demand-card__foot">
                  <div class="demand-card__facts">
                    <span><van-icon name="clock-o" />{{ formatTime(item.startTime) }} 截止</span>
                  </div>
                  <span class="group-card__join">立即参与</span>
                </div>
              </div>
            </template>
          </CursorList>

          <CursorList
            v-else
            ref="listRef"
            :fetcher="fetchPage"
            row-key="demandId"
            :columns="3"
            empty-text="这个筛选下还没有需求，换个城市或类型看看"
          >
            <template #item="{ item }">
              <div class="card demand-card" @click="router.push(`/demand/${item.demandId}`)">
                <div class="demand-card__head">
                  <div
                    class="demand-card__icon"
                    :style="{ background: typeMeta(item.activityType).background, color: typeMeta(item.activityType).color }"
                  >
                    <van-icon :name="typeMeta(item.activityType).icon" />
                  </div>
                  <div class="demand-card__title">{{ item.title }}</div>
                </div>
                <div class="demand-card__tags">
                  <van-tag :color="statusColor(item.status)" plain>{{ statusText(item.status) }}</van-tag>
                  <van-tag v-if="isMine(item)" type="primary" plain>我发布</van-tag>
                </div>
                <div class="demand-card__meta">
                  <span>{{ item.activityType }}</span>
                  <span>{{ formatTime(item.startTime) }}</span>
                </div>
                <div class="demand-card__place">
                  <van-icon name="location-o" />
                  <span>{{ item.locationName || '地点待定' }}</span>
                </div>
                <div class="demand-card__foot">
                  <div class="demand-card__facts">
                    <span>
                      <van-icon name="friends-o" />
                      {{ item.joinedCount ?? 1 }}/{{ item.needCount }} 人
                    </span>
                    <span class="demand-card__fee">{{ feeText(item.feeMode) }}</span>
                  </div>
                  <van-icon name="arrow" class="demand-card__arrow" />
                </div>
              </div>
            </template>
          </CursorList>

          <div v-if="isMarket" class="home__more" @click="router.push('/market')">
            进入二手市场，看全部闲置 <van-icon name="arrow" />
          </div>
        </div>
      </main>

      <aside class="home__aside">
        <div class="card aside-card">
          <div class="aside-card__head">
            <strong>可能认识的人</strong>
            <span @click="router.push('/social')">更多 <van-icon name="arrow" /></span>
          </div>
          <ul class="aside-users">
            <li v-for="user in recommend" :key="user.userId" @click="router.push('/social')">
              <UserAvatar :src="user.avatarUrl || ''" :name="user.nickname || '觅'" :size="34" />
              <div class="aside-users__main">
                <strong>{{ user.nickname || `用户 ${user.userId}` }}</strong>
                <span>{{ user.distance || '附近' }} · {{ levelOf(user.authLevel) }}</span>
              </div>
              <span class="aside-users__action">加搭子</span>
            </li>
          </ul>
          <p v-if="!recommend.length" class="muted aside-card__empty">附近还没有人，去交友中心看看</p>
          <button type="button" class="aside-card__cta" @click="router.push('/social')">
            <van-icon name="fire-o" />
            去滑卡匹配
          </button>
        </div>

        <div class="card aside-card">
          <div class="aside-card__head">
            <strong>新鲜闲置</strong>
            <span @click="router.push('/market')">逛街 <van-icon name="arrow" /></span>
          </div>
          <ul class="aside-goods">
            <li v-for="goods in freshGoods" :key="goods.itemId" @click="router.push(`/market/${goods.itemId}`)">
              <div class="aside-goods__cover" :style="{ background: themeOf(goods.category).background }">
                <img v-if="goods.imageUrl" :src="goods.imageUrl" :alt="goods.title" />
                <van-icon v-else :name="themeOf(goods.category).icon" :style="{ color: themeOf(goods.category).color }" />
              </div>
              <div class="aside-goods__main">
                <strong>{{ goods.title }}</strong>
                <span>￥{{ goods.price }} · {{ goods.condition }}</span>
              </div>
            </li>
          </ul>
          <p v-if="!freshGoods.length" class="muted aside-card__empty">还没有人卖东西，你可以第一个发</p>
          <button type="button" class="aside-card__cta aside-card__cta--ghost" @click="goMarketPublish">
            <van-icon name="plus" />
            卖个闲置
          </button>
        </div>
      </aside>
    </div>

    <div class="home__fab mobile-only">
      <van-button type="primary" round icon="edit" @click="onPublish">发需求</van-button>
    </div>

    <TabBar />

    <CityPicker v-model:show="cityPicker" :value="cityCode" @select="onSelectCity" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listSecondhandItems } from '@/api/secondhand'
import { nearbyUsers } from '@/api/match'
import { showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import CityPicker from '@/components/CityPicker.vue'
import TabBar from '@/components/TabBar.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { pageDemands, pageJoinableDemands } from '@/api/demand'
import { useUserStore } from '@/stores/user'
import { cityNameOf } from '@/constants/regions'
import { categoryTheme } from '@/constants/secondhand'
import {
  ACTIVITY_TYPES,
  AUTH_LEVEL,
  DEMAND_STATUS,
  DEMAND_STATUS_COLOR,
  FEE_MODE,
  label as enumLabel
} from '@/constants/enums'

const router = useRouter()
const userStore = useUserStore()

const types = ACTIVITY_TYPES
const TYPE_META = {
  运动: { icon: 'fire-o', background: '#fff0e8', color: '#f4511e' },
  学习: { icon: 'notes-o', background: '#eef4ff', color: '#2f6fed' },
  餐饮: { icon: 'shop-o', background: '#fff7e6', color: '#b76e00' },
  出行: { icon: 'logistics', background: '#ecfdf3', color: '#0f9f6e' },
  拼单: { icon: 'friends-o', background: '#f5efff', color: '#7a4bcf' }
}
const cityCode = ref('')
const cityPicker = ref(false)
const activityType = ref('')
const listRef = ref(null)
const marketListRef = ref(null)
const groupListRef = ref(null)
/**
 * 拼单团购是广场的第三个模式：它和需求广场共用类型筛选，
 * 但只列"能参与的"（招募中、未满员、未截止、非自己发起、自己没参与）。
 */
const groupMode = ref(false)
const recommend = ref([])
const freshGoods = ref([])

// 二手单独占用一个"分类"位：它不属于活动类型，但必须和运动/学习这些同级出现
const MARKET_TYPE = '二手'
const isMarket = computed(() => activityType.value === MARKET_TYPE)
const isGroup = computed(() => groupMode.value && !isMarket.value)

const levelText = computed(() => enumLabel(AUTH_LEVEL, userStore.authLevel))
const cityLabel = computed(() => cityNameOf(cityCode.value))
const nickname = computed(() => userStore.nickname)

function levelOf(level) {
  return enumLabel(AUTH_LEVEL, Number(level) || 1, 'L1')
}

function themeOf(category) {
  return categoryTheme(category)
}

async function loadAside() {
  // 侧栏只是"帮你更快进入核心功能"的补充信息，接口失败时静默降级，不影响主页列表
  try {
    const page = await nearbyUsers({ size: 4, cityCode: cityCode.value || undefined })
    recommend.value = page?.list || []
  } catch (e) {
    recommend.value = []
  }
  try {
    const page = await listSecondhandItems({ size: 4, cityCode: cityCode.value || undefined })
    freshGoods.value = page?.list || []
  } catch (e) {
    freshGoods.value = []
  }
}

function onSelectCity({ code }) {
  cityCode.value = code
  listRef.value?.refresh()
  marketListRef.value?.refresh()
  groupListRef.value?.refresh()
  loadAside()
}

function fetchMarketPage({ cursor, size }) {
  return listSecondhandItems({ cursor, size, cityCode: cityCode.value || undefined })
}

function fetchJoinablePage({ cursor, size }) {
  return pageJoinableDemands({
    cursor,
    size,
    cityCode: cityCode.value || undefined,
    activityType: activityType.value || undefined
  })
}

function switchMode(mode) {
  if (mode === 'market') {
    groupMode.value = false
    if (isMarket.value) return
    activityType.value = MARKET_TYPE
    marketListRef.value?.refresh()
    return
  }
  if (mode === 'group') {
    // 从二手切回来时先把 MARKET_TYPE 这个伪分类清掉，否则筛选条件会带到拼单列表
    if (isMarket.value) activityType.value = ''
    groupMode.value = true
    groupListRef.value?.refresh()
    return
  }
  groupMode.value = false
  if (!isMarket.value) return
  activityType.value = ''
  listRef.value?.refresh()
}

function refreshCurrent() {
  if (isMarket.value) marketListRef.value?.refresh()
  else if (isGroup.value) groupListRef.value?.refresh()
  else listRef.value?.refresh()
  loadAside()
}

function refreshDemandLike() {
  if (isGroup.value) groupListRef.value?.refresh()
  else listRef.value?.refresh()
}

function isMine(item) {
  return String(item.publisherId || '') && String(item.publisherId) === String(userStore.userId || '')
}

function fetchPage({ cursor, size }) {
  return pageDemands({
    cursor,
    size,
    cityCode: cityCode.value || undefined,
    activityType: activityType.value || undefined
  })
}

function toggleType(type) {
  // 从"二手"切回活动类型时，需求列表才有意义
  activityType.value = activityType.value === type ? '' : type
  refreshDemandLike()
}

function clearType() {
  activityType.value = ''
  refreshDemandLike()
}

function remainOf(item) {
  const need = Number(item?.needCount || 0)
  const joined = Number(item?.joinedCount || 1)
  return Math.max(need - joined, 0)
}

function percentOf(item) {
  const need = Number(item?.needCount || 0)
  if (need <= 0) return 0
  return Math.min(100, Math.round((Number(item?.joinedCount || 1) * 100) / need))
}

function statusText(status) {
  return enumLabel(DEMAND_STATUS, Number(status), '—')
}

function statusColor(status) {
  return DEMAND_STATUS_COLOR[Number(status)] || '#86909c'
}

function feeText(feeMode) {
  return enumLabel(FEE_MODE, Number(feeMode), '—')
}

function typeMeta(type) {
  return TYPE_META[type] || { icon: 'apps-o', background: '#f2f3f5', color: '#86909c' }
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(5, 16) : '待定'
}

function onPublish() {
  if (userStore.authLevel < 2) {
    showToast('发布需求需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: '/publish' } })
    return
  }
  router.push('/publish')
}

function goMarketPublish() {
  if (userStore.authLevel < 2) {
    showToast('发布闲置需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: '/market/publish' } })
    return
  }
  router.push('/market/publish')
}

onMounted(loadAside)
</script>

<style scoped>
.home {
  background:
    radial-gradient(80% 26% at 100% 0%, rgba(255, 122, 69, 0.08), transparent 62%),
    linear-gradient(180deg, #fbfbfc 0%, #f5f6f8 30%, #f5f6f8 100%);
}

/* ---------- 顶部导航 ---------- */
.home__auth,
.home__nav-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 10px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1;
  background: #fff1e9;
  color: var(--mida-primary-deep);
}

.home__nav-link {
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.06);
  color: #626a75;
}

.home__nav-link .van-icon {
  color: var(--mida-primary);
  font-size: 13px;
}

/* ---------- Hero ---------- */
.home__hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
  padding: 20px 20px 4px;
}

.home__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--mida-primary-deep);
  letter-spacing: 0.3px;
}

.home__hello h1 {
  margin: 0;
  font-size: 24px;
  line-height: 1.3;
  letter-spacing: 0.2px;
}

.home__sub {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--mida-text-weak);
  line-height: 1.6;
}

.home__actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.home__btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 40px;
  padding: 0 16px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 12px;
  background: #fff;
  color: #303540;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  transition: transform 0.16s ease, box-shadow 0.16s ease, border-color 0.16s ease;
}

.home__btn:hover {
  transform: translateY(-1px);
  border-color: rgba(255, 122, 69, 0.3);
  box-shadow: 0 8px 18px rgba(31, 35, 41, 0.08);
}

.home__btn--primary {
  border-color: transparent;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  box-shadow: 0 10px 22px rgba(244, 81, 30, 0.26);
}

/* ---------- 双核心入口 ---------- */
.home__entries {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  padding: 16px 20px 0;
}

.entry {
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px;
  border-radius: 18px;
  border: 1px solid rgba(31, 35, 41, 0.05);
  background: #fff;
  box-shadow: 0 8px 24px rgba(31, 35, 41, 0.05);
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.entry:hover {
  transform: translateY(-2px);
  box-shadow: 0 16px 34px rgba(31, 35, 41, 0.11);
}

.entry::after {
  content: '';
  position: absolute;
  right: -40px;
  top: -60px;
  width: 150px;
  height: 150px;
  border-radius: 50%;
  pointer-events: none;
}

.entry--social::after {
  background: radial-gradient(circle, rgba(122, 75, 207, 0.12), transparent 68%);
}

.entry--market::after {
  background: radial-gradient(circle, rgba(255, 122, 69, 0.16), transparent 68%);
}

.entry__icon {
  position: relative;
  z-index: 1;
  flex: none;
  width: 48px;
  height: 48px;
  border-radius: 15px;
  display: grid;
  place-items: center;
  font-size: 23px;
  color: #fff;
}

.entry--social .entry__icon {
  background: linear-gradient(140deg, #9c7bf0, #6a45cc);
  box-shadow: 0 10px 20px rgba(106, 69, 204, 0.26);
}

.entry--market .entry__icon {
  background: linear-gradient(140deg, #ff9a6c, #f4511e);
  box-shadow: 0 10px 20px rgba(244, 81, 30, 0.26);
}

.entry__body {
  position: relative;
  z-index: 1;
  flex: 1;
  min-width: 0;
}

.entry__body h2 {
  margin: 0;
  font-size: 16px;
  letter-spacing: 0.2px;
}

.entry__body p {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--mida-text-weak);
}

.entry__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.entry__chips span {
  padding: 2px 8px;
  border-radius: 999px;
  background: #f6f7f9;
  color: #626a75;
  font-size: 11px;
}

.entry__go {
  position: relative;
  z-index: 1;
  flex: none;
  color: #c2c7ce;
  font-size: 15px;
}

/* ---------- 主体两栏 ---------- */
.home__body {
  display: block;
  padding: 6px 0 0;
}

.home__toolbar {
  position: relative;
  padding: 14px 20px 0;
}

.home__toolbar-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.home__city {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 36px;
  padding: 0 12px;
  border: 1px solid rgba(31, 35, 41, 0.06);
  border-radius: 11px;
  background: #fff;
  box-shadow: 0 3px 10px rgba(31, 35, 41, 0.04);
  font-size: 13px;
  font-weight: 500;
  color: var(--mida-text);
  font-family: inherit;
  cursor: pointer;
}

.home__city > .van-icon:first-child {
  color: var(--mida-primary);
  font-size: 15px;
}

.home__caret {
  color: var(--mida-text-weak) !important;
  font-size: 11px !important;
}

.home__seg {
  display: inline-flex;
  gap: 2px;
  padding: 3px;
  border-radius: 12px;
  background: #eceef2;
}

.home__seg button {
  height: 30px;
  padding: 0 14px;
  border: none;
  border-radius: 9px;
  background: transparent;
  color: #626a75;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
  transition: background 0.16s ease, color 0.16s ease, box-shadow 0.16s ease;
}

.home__seg button.is-active {
  background: #fff;
  color: var(--mida-primary-deep);
  font-weight: 600;
  box-shadow: 0 2px 8px rgba(31, 35, 41, 0.09);
}

.home__refresh {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 36px;
  padding: 0 13px;
  border: 1px solid rgba(255, 122, 69, 0.2);
  border-radius: 11px;
  background: #fff;
  color: var(--mida-primary-deep);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.home__types {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.home__type {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 32px;
  padding: 0 13px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 999px;
  background: #fff;
  color: #4e5969;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.18s ease;
}

.home__type:hover {
  border-color: rgba(255, 122, 69, 0.26);
  color: var(--mida-primary-deep);
}

.home__type--active {
  border-color: transparent;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  box-shadow: 0 6px 16px rgba(244, 81, 30, 0.24);
}

.home__type--active:hover {
  color: #fff;
}

.home__market-tip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
  padding: 10px 14px;
  border-radius: 12px;
  background: #fff7f2;
  border: 1px dashed rgba(255, 122, 69, 0.28);
}

.home__more-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border: none;
  background: transparent;
  color: var(--mida-primary-deep);
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.home__list {
  padding: 14px 20px 96px;
}

.home__more {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  margin-top: 12px;
  padding: 10px;
  font-size: 13px;
  color: var(--mida-primary-deep);
  cursor: pointer;
}

/* ---------- 需求 / 闲置卡片 ---------- */
.demand-card {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 16px 18px 14px;
  border-radius: 16px;
  border: 1px solid rgba(255, 122, 69, 0.08);
  box-shadow: 0 6px 20px rgba(31, 35, 41, 0.05);
  transition: box-shadow 0.2s ease, transform 0.2s ease, border-color 0.2s ease;
  cursor: pointer;
}

.demand-card:hover {
  transform: translateY(-2px);
  border-color: rgba(255, 122, 69, 0.2);
  box-shadow: 0 12px 28px rgba(31, 35, 41, 0.1);
}

.demand-card__head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.demand-card__icon {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.demand-card__title {
  flex: 1;
  min-width: 0;
  padding-top: 1px;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.42;
  word-break: break-all;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.demand-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.demand-card__tags :deep(.van-tag) {
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
}

.demand-card__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 12px;
  margin-top: 10px;
  font-size: 12.5px;
  color: #4e5969;
}

.demand-card__meta span:first-child {
  color: #303540;
  font-weight: 500;
}

.demand-card__place {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  font-size: 12.5px;
  color: #4e5969;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.demand-card__place .van-icon {
  flex: none;
  color: #a9afb8;
  font-size: 14px;
}

.demand-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: auto;
  padding-top: 11px;
  border-top: 1px solid #f1f2f4;
}

.demand-card__facts {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: var(--mida-text-weak);
}

.demand-card__facts span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.demand-card__fee {
  padding: 2px 8px;
  border-radius: 999px;
  background: #f7f8fa;
  color: #626a75;
}

.demand-card__arrow {
  color: #c2c7ce;
  font-size: 15px;
}

.group-card__bar {
  margin: 10px 0 6px;
}

.group-card__join {
  padding: 3px 10px;
  border-radius: 999px;
  background: #fff2e8;
  color: #ff7a45;
  font-size: 12px;
  font-weight: 600;
}

.goods-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.goods-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 12px 28px rgba(31, 35, 41, 0.1);
}

.goods-card__cover {
  position: relative;
  width: 100%;
  aspect-ratio: 1 / 1;
  border-radius: 11px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #c8ccd4;
  font-size: 28px;
}

.goods-card__cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.goods-card__condition {
  position: absolute;
  left: 6px;
  top: 6px;
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(0, 0, 0, 0.32);
  color: #fff;
  font-size: 10px;
}

.goods-card__title {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.goods-card__foot {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}

.goods-card__price {
  font-size: 15px;
  font-weight: 700;
  color: var(--mida-primary-deep);
}

/* ---------- 侧栏 ---------- */
.home__aside {
  display: none;
}

.aside-card {
  margin-bottom: 12px;
  padding: 16px;
}

.aside-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.aside-card__head strong {
  font-size: 14px;
}

.aside-card__head span {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 11.5px;
  color: var(--mida-text-weak);
  cursor: pointer;
}

.aside-users,
.aside-goods {
  list-style: none;
  margin: 0;
  padding: 0;
}

.aside-users li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 6px;
  border-radius: 10px;
  cursor: pointer;
}

.aside-users li:hover {
  background: #f7f8fa;
}

.aside-users__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.aside-users__main strong {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.aside-users__main span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.aside-users__action {
  flex: none;
  padding: 3px 9px;
  border-radius: 999px;
  background: var(--mida-primary-soft);
  color: var(--mida-primary-deep);
  font-size: 11px;
}

.aside-goods li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 6px;
  border-radius: 10px;
  cursor: pointer;
}

.aside-goods li:hover {
  background: #f7f8fa;
}

.aside-goods__cover {
  flex: none;
  width: 42px;
  height: 42px;
  border-radius: 10px;
  overflow: hidden;
  display: grid;
  place-items: center;
  font-size: 18px;
}

.aside-goods__cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.aside-goods__main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.aside-goods__main strong {
  font-size: 12.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.aside-goods__main span {
  margin-top: 2px;
  font-size: 11px;
  color: var(--mida-primary-deep);
}

.aside-card__empty {
  margin: 6px 0 10px;
}

.aside-card__cta {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  width: 100%;
  height: 36px;
  margin-top: 10px;
  border: none;
  border-radius: 11px;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
  box-shadow: 0 8px 18px rgba(244, 81, 30, 0.22);
}

.aside-card__cta--ghost {
  background: #fff;
  border: 1px solid rgba(255, 122, 69, 0.28);
  color: var(--mida-primary-deep);
  box-shadow: none;
}

.home__fab {
  position: fixed;
  right: max(20px, calc((100vw - var(--mida-shell-width)) / 2 + 20px));
  bottom: calc(78px + env(safe-area-inset-bottom));
  z-index: 18;
}

.home__fab .van-button {
  height: 44px;
  padding: 0 20px;
  border: none;
  font-size: 14px;
  font-weight: 500;
  box-shadow: 0 10px 24px rgba(244, 81, 30, 0.3);
}

@media (max-width: 720px) {
  .home__hero {
    flex-direction: column;
    align-items: stretch;
    gap: 14px;
    padding: 16px 14px 0;
  }

  .home__hello h1 {
    font-size: 20px;
  }

  .home__actions {
    justify-content: flex-start;
    gap: 8px;
  }

  .home__btn {
    height: 36px;
    padding: 0 13px;
    font-size: 12px;
  }

  .home__entries {
    grid-template-columns: 1fr;
    padding: 12px 14px 0;
  }

  .entry {
    padding: 14px;
  }

  .home__toolbar,
  .home__list {
    padding-left: 14px;
    padding-right: 14px;
  }

  /* 手机上工具栏放不下三个控件，刷新收成图标按钮 */
  .home__refresh {
    width: 36px;
    padding: 0;
    justify-content: center;
    flex: none;
  }

  .home__refresh-text {
    display: none;
  }

  .home__seg button {
    padding: 0 11px;
  }

  .demand-card {
    padding: 13px 13px 11px;
  }

  .demand-card__title {
    font-size: 14px;
  }

  .demand-card__facts {
    gap: 8px;
    font-size: 11.5px;
  }

  .home__fab {
    right: 14px;
  }
}

/* 桌面端：正文两栏 + 更紧凑的 Hero */
@media (min-width: 1024px) {
  .home__hero {
    padding: 26px 28px 2px;
  }

  .home__hello h1 {
    font-size: 26px;
  }

  .home__entries {
    padding: 18px 28px 0;
  }

  .home__entries .entry--social {
    background: linear-gradient(120deg, #fdfbff 0%, #f6f1ff 60%, #f1e9ff 100%);
    border-color: rgba(122, 75, 207, 0.12);
  }

  .home__entries .entry--market {
    background: linear-gradient(120deg, #fffdfb 0%, #fff5ec 60%, #ffe9d9 100%);
    border-color: rgba(255, 122, 69, 0.14);
  }

  .home__entries .entry__body h2 {
    font-size: 17px;
  }

  .home__body {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 296px;
    gap: 18px;
    padding: 0 28px;
    align-items: start;
  }

  .home__toolbar {
    padding: 16px 0 0;
  }

  .home__list {
    padding: 14px 0 60px;
  }

  .home__aside {
    display: block;
    position: sticky;
    top: 78px;
    padding-top: 16px;
  }

  .home__more {
    margin: 12px 0 40px;
  }

  .home__fab {
    display: none;
  }
}
</style>
