<template>
  <div class="page social">
    <van-nav-bar title="交友中心" left-arrow fixed placeholder @click-left="router.back()">
      <template #right>
        <span class="social__nav-link" @click="router.push('/friends')">我的搭子</span>
      </template>
    </van-nav-bar>

    <header class="social__hero">
      <div class="social__hero-text">
        <p class="social__eyebrow"><van-icon name="friends-o" /> 交友中心</p>
        <h1>认识一个刚好合拍的人</h1>
        <p class="social__sub">
          按城市、性别、距离筛选同城同学；滑卡互相喜欢就能直接开聊。名片与聊天需要 L2 实名认证。
        </p>
      </div>
      <div class="social__stats">
        <div>
          <strong>{{ nearbyCount ?? '—' }}</strong>
          <span>附近可见</span>
        </div>
        <div>
          <strong>{{ friendCount ?? '—' }}</strong>
          <span>我的搭子</span>
        </div>
        <div>
          <strong>{{ pendingCount }}</strong>
          <span>等待回应</span>
        </div>
      </div>
    </header>

    <div class="social__tabs">
      <button
        v-for="item in TABS"
        :key="item.value"
        type="button"
        :class="{ 'is-active': tab === item.value }"
        @click="switchTab(item.value)"
      >
        <van-icon :name="item.icon" />
        {{ item.label }}
      </button>
      <button
        v-if="tab !== 'friends'"
        type="button"
        class="social__filter-toggle"
        @click="filterOpen = !filterOpen"
      >
        <van-icon name="filter-o" />
        筛选
      </button>
    </div>

    <div class="social__body" :class="{ 'social__body--wide': tab === 'friends' }">
      <aside v-if="tab !== 'friends'" class="social__filters" :class="{ 'is-open': filterOpen }">
        <div class="filter-block">
          <p class="filter-title">城市</p>
          <button type="button" class="filter-city" @click="cityPicker = true">
            <van-icon name="location-o" />
            <span>{{ cityLabel }}</span>
            <van-icon name="arrow-down" class="filter-city__caret" />
          </button>
        </div>

        <div class="filter-block">
          <p class="filter-title">性别</p>
          <div class="filter-chips">
            <button
              v-for="item in GENDERS"
              :key="item.value"
              type="button"
              :class="{ 'is-active': gender === item.value }"
              @click="setGender(item.value)"
            >
              {{ item.label }}
            </button>
          </div>
        </div>

        <div class="filter-block">
          <p class="filter-title">搜索半径</p>
          <div class="filter-chips">
            <button
              v-for="item in RADIUS"
              :key="item.value"
              type="button"
              :class="{ 'is-active': radius === item.value }"
              @click="setRadius(item.value)"
            >
              {{ item.label }}
            </button>
          </div>
        </div>

        <div class="filter-block">
          <p class="filter-title">当前定位</p>
          <van-button size="small" block type="primary" :loading="locating" @click="onLocate">
            {{ located ? '重新上报定位' : '上报定位' }}
          </van-button>
          <p class="muted filter-tip">
            定位每 30 秒最多上报一次；距离为后端模糊化结果，不返回精确坐标。
          </p>
        </div>
      </aside>

      <section class="social__content">
        <div class="social__toolbar">
          <span class="social__count">{{ contentHint }}</span>
          <button type="button" class="social__refresh" @click="refreshCurrent">
            <van-icon name="replay" />
            刷新
          </button>
        </div>

        <!-- 附近的人 -->
        <template v-if="tab === 'nearby'">
          <CursorList
            ref="nearbyListRef"
            :fetcher="fetchNearby"
            row-key="userId"
            :columns="3"
            empty-text="附近暂时没有人，换个半径或先上报定位"
          >
            <template #item="{ item }">
              <article class="person-card">
                <header class="person-card__head">
                  <UserAvatar :src="item.avatarUrl || ''" :name="item.nickname || '觅'" :size="46" />
                  <div class="person-card__id">
                    <strong>{{ item.nickname || `用户 ${item.userId}` }}</strong>
                    <span>{{ genderText(item.gender) }} · {{ item.distance || '附近' }}</span>
                  </div>
                  <span class="person-card__level">L{{ item.authLevel || 1 }}</span>
                </header>
                <p class="person-card__sign">{{ item.signature || '这个人还没有写签名' }}</p>
                <footer class="person-card__foot">
                  <button type="button" class="person-card__ghost" @click="openCard(item)">看名片</button>
                  <button
                    type="button"
                    class="person-card__primary"
                    :class="{ 'is-done': isRequested(item) }"
                    :disabled="isRequested(item) || liking === String(item.userId)"
                    @click="onLike(item)"
                  >
                    {{ isRequested(item) ? '已申请' : '加搭子' }}
                  </button>
                </footer>
              </article>
            </template>
          </CursorList>
        </template>

        <!-- 心动滑卡 -->
        <template v-else-if="tab === 'match'">
          <StateView
            :loading="matchLoading"
            :error="matchError"
            :empty="!matchLoading && !matchError && !current"
            empty-text="附近没有更多可滑的人了，稍后再来或扩大半径"
            @retry="loadMatchCandidates"
          >
            <div v-if="current" class="match">
              <div class="match__card">
                <UserAvatar :src="current.avatarUrl || ''" :name="current.nickname || '觅'" :size="88" />
                <h2>
                  {{ current.nickname || `用户 ${current.userId}` }}
                  <span class="match__level">L{{ current.authLevel || 1 }}</span>
                </h2>
                <p class="match__meta">
                  {{ genderText(current.gender) }} · {{ current.distance || '附近' }}
                </p>
                <p class="match__sign">{{ current.signature || '这个人还没有写签名' }}</p>
                <p class="muted match__quota">今日剩余匹配次数：{{ remainQuota ?? '—' }}</p>
              </div>
              <div class="match__actions">
                <button type="button" class="match__skip" :disabled="submitting" @click="onSwipe(2)">
                  <van-icon name="cross" />
                  跳过
                </button>
                <button type="button" class="match__like" :disabled="submitting" @click="onSwipe(1)">
                  <van-icon name="like-o" />
                  加搭子
                </button>
              </div>
              <button type="button" class="match__detail" @click="openCard(current)">查看完整名片 ›</button>
            </div>
          </StateView>
        </template>

        <!-- 我的搭子 -->
        <template v-else>
          <CursorList
            ref="friendListRef"
            :fetcher="fetchFriends"
            row-key="userId"
            empty-text="还没有搭子，去附近或滑卡加一个"
          >
            <template #item="{ item }">
              <div class="friend-row">
                <UserAvatar :src="item.avatarUrl || ''" :name="item.nickname || '觅'" :size="44" />
                <div class="friend-row__main">
                  <strong>
                    {{ item.nickname }}
                    <span v-if="item.authLevel" class="friend-row__level">L{{ item.authLevel }}</span>
                  </strong>
                  <span class="friend-row__sub">
                    已互相关注<template v-if="matchedAtText(item.createdAt)"> · {{ matchedAtText(item.createdAt) }}</template>
                  </span>
                </div>
                <button type="button" class="friend-row__ghost" @click="onTransfer(item)">转账</button>
                <button type="button" class="friend-row__primary" @click="onChat(item)">发消息</button>
              </div>
            </template>
          </CursorList>
        </template>
      </section>
    </div>

    <TabBar />

    <CityPicker v-model:show="cityPicker" :value="cityCode" @select="onSelectCity" />
    <UserCardPopup v-model:show="cardShow" :user-id="cardUserId" @swipe="onCardSwipe" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showDialog, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import CityPicker from '@/components/CityPicker.vue'
import StateView from '@/components/StateView.vue'
import TabBar from '@/components/TabBar.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import UserCardPopup from '@/components/UserCardPopup.vue'
import { listFriends } from '@/api/friend'
import { myMatches, nearbyUsers, reportLocation, swipe } from '@/api/match'
import { addFriendRequest, loadFriendRequests } from '@/utils/friendRequests'
import { matchedAtText, normalizeMatch } from '@/utils/friendList'
import { ensureLocalThread, isRealSessionId } from '@/utils/localChat'
import { cityNameOf } from '@/constants/regions'
import { cityCenterOf } from '@/constants/cities'

const router = useRouter()
const route = useRoute()

const TABS = [
  { value: 'nearby', label: '附近的人', icon: 'location-o' },
  { value: 'match', label: '心动滑卡', icon: 'like-o' },
  { value: 'friends', label: '我的搭子', icon: 'friends-o' }
]
const GENDERS = [
  { value: 0, label: '不限' },
  { value: 1, label: '男生' },
  { value: 2, label: '女生' }
]
const RADIUS = [
  { value: 1000, label: '1km' },
  { value: 3000, label: '3km' },
  { value: 10000, label: '10km' }
]
const GENDER_TEXT = { 0: '未设置', 1: '男', 2: '女' }

const tab = ref('nearby')
const filterOpen = ref(false)
const cityCode = ref('513401')
const cityPicker = ref(false)
const radius = ref(3000)
const gender = ref(0)
const locating = ref(false)
const located = ref(false)
const liking = ref('')

const nearbyListRef = ref(null)
const friendListRef = ref(null)
const nearbyCount = ref(null)
const friendCount = ref(null)
const pendingCount = ref(loadFriendRequests().length)
const requestedIds = ref(new Set(loadFriendRequests().map((item) => String(item.userId))))

const cardShow = ref(false)
const cardUserId = ref('')

const matchLoading = ref(false)
const matchError = ref(null)
const candidates = ref([])
const matchIndex = ref(0)
const submitting = ref(false)
const remainQuota = ref(null)

const cityLabel = computed(() => cityNameOf(cityCode.value))
const current = computed(() => candidates.value[matchIndex.value] || null)
const contentHint = computed(() => {
  if (tab.value === 'match') return `${cityLabel.value} · ${radiusLabel(radius.value)} 内可匹配`
  if (tab.value === 'friends') return '互相加过的搭子会出现在这里'
  return `${cityLabel.value} · ${radiusLabel(radius.value)} · ${genderLabel(gender.value)}`
})

function radiusLabel(value) {
  const item = RADIUS.find((row) => row.value === Number(value))
  return item ? item.label : '附近'
}

function genderLabel(value) {
  const item = GENDERS.find((row) => row.value === Number(value))
  return item ? item.label : '不限'
}

function genderText(value) {
  return GENDER_TEXT[Number(value)] || '未设置'
}

function isRequested(item) {
  return requestedIds.value.has(String(item?.userId || ''))
}

function markRequested(userId) {
  const next = new Set(requestedIds.value)
  next.add(String(userId))
  requestedIds.value = next
  pendingCount.value = loadFriendRequests().length
}

function switchTab(value) {
  if (tab.value === value) return
  tab.value = value
  // 侧边栏可以直接用 ?tab= 定位到某个子页，这里同步地址，刷新后仍停在同一个 tab
  router.replace({ query: { ...route.query, tab: value } })
  if (value === 'match' && !candidates.value.length) loadMatchCandidates()
}

function setGender(value) {
  if (gender.value === value) return
  gender.value = value
  nearbyListRef.value?.refresh()
}

function setRadius(value) {
  if (radius.value === value) return
  radius.value = value
  nearbyListRef.value?.refresh()
  candidates.value = []
  matchIndex.value = 0
}

/**
 * 按所选城市中心上报定位。
 * 附近列表以"我上报的坐标"为圆心、在 geo:online:<cityCode> 里查半径，
 * 城市和坐标必须是同一个地方；浏览器定位在本机却选了别的城市时，
 * 坐标会落进错误的 GEO，距离算出上千公里，列表永远为空。
 */
async function reportCityCenter(code) {
  const center = cityCenterOf(code)
  if (!center) return false
  await reportLocation({ longitude: center[0], latitude: center[1], cityCode: code })
  located.value = true
  return true
}

async function onSelectCity({ code }) {
  cityCode.value = code
  candidates.value = []
  matchIndex.value = 0
  // 切到具体城市就落到该城市中心，换个城市立刻能看到那座城市的人
  if (code) {
    try {
      await reportCityCenter(code)
      showToast(`已定位到${cityNameOf(code)}`)
    } catch (e) {
      // 上报失败也让列表刷新，至少能看到服务端已有数据
    }
  }
  nearbyListRef.value?.refresh()
}

function refreshCurrent() {
  if (tab.value === 'nearby') nearbyListRef.value?.refresh()
  else if (tab.value === 'friends') friendListRef.value?.refresh()
  else loadMatchCandidates()
}

function fetchNearby({ cursor, size }) {
  return nearbyUsers({
    radius: radius.value,
    gender: gender.value || undefined,
    cityCode: cityCode.value || '513401',
    cursor,
    size
  }).then((page) => {
    if (!cursor) nearbyCount.value = page?.list?.length ?? 0
    return page
  })
}

async function fetchFriends({ cursor, size }) {
  const page = await listFriends({ cursor, size })
  const rows = (page?.list || [])
    .map((item) => ({ ...normalizeMatch(item), authLevel: Number(item.authLevel || 0) }))
    // 后端没有建会话接口时，先把搭子落成本地会话，消息页才能直接聊
    .filter((item) => Boolean(item.userId))
  rows.forEach((item) => {
    if (!isRealSessionId(item.sessionId)) ensureLocalThread(item)
  })
  if (!cursor) friendCount.value = rows.length
  return {
    list: rows,
    nextCursor: page?.nextCursor || '',
    hasMore: typeof page?.hasMore === 'boolean' ? page.hasMore : Boolean(page?.nextCursor)
  }
}

async function loadMatchCandidates() {
  matchLoading.value = true
  matchError.value = null
  try {
    const page = await nearbyUsers({
      radius: radius.value,
      gender: gender.value || undefined,
      cityCode: cityCode.value || '513401',
      size: 20
    })
    candidates.value = page?.list || []
    matchIndex.value = 0
    const matches = await myMatches({ size: 1 })
    remainQuota.value = matches?.remainQuota ?? null
  } catch (e) {
    matchError.value = e
    candidates.value = []
  } finally {
    matchLoading.value = false
  }
}

async function like(targetId, nickname = '') {
  liking.value = String(targetId)
  try {
    const data = await swipe({ targetId: String(targetId), action: 1 })
    if (data?.matched) {
      // 已成为搭子：立刻从"附近的人"移除，和刷新后后端不再返回保持一致
      nearbyListRef.value?.removeItem?.((item) => String(item.userId) === String(targetId))
      nearbyCount.value = Math.max(0, Number(nearbyCount.value || 0) - 1)
      friendCount.value = Number(friendCount.value || 0) + 1
      try {
        await showDialog({
          title: '你们成为搭子了',
          message: '对方也加了你，去聊聊吧',
          showCancelButton: true,
          confirmButtonText: '去聊天'
        })
        if (data.sessionId) router.push(`/chat/${data.sessionId}`)
      } catch (e) {
        // 用户点了取消，留在列表
      }
    } else {
      addFriendRequest({ userId: String(targetId), nickname })
      markRequested(targetId)
      showToast('已发送搭子申请，等对方回应')
    }
  } catch (e) {
    // 错误提示已由请求层统一弹出
  } finally {
    liking.value = ''
  }
}

async function onLike(item) {
  if (isRequested(item)) return
  await like(item.userId, item.nickname)
}

async function onSwipe(action) {
  if (!current.value || submitting.value) return
  submitting.value = true
  const target = current.value
  try {
    const data = await swipe({ targetId: target.userId, action })
    if (data?.matched) {
      try {
        await showDialog({
          title: '你们成为搭子了',
          message: '对方也加了你，去聊聊吧',
          confirmButtonText: '去聊天'
        })
        if (data.sessionId) router.push(`/chat/${data.sessionId}`)
      } catch (e) {
        // 取消后继续滑下一位
      }
    } else if (Number(action) === 1) {
      addFriendRequest({ userId: target.userId, nickname: target.nickname })
      markRequested(target.userId)
      showToast('已发送搭子申请，等对方回应')
    }
    matchIndex.value += 1
    if (remainQuota.value !== null && remainQuota.value > 0) remainQuota.value -= 1
    if (matchIndex.value >= candidates.value.length) loadMatchCandidates()
  } catch (e) {
    // 失败时停留在当前卡片，方便重试
  } finally {
    submitting.value = false
  }
}

function openCard(item) {
  cardUserId.value = String(item.userId)
  cardShow.value = true
}

function onCardSwipe(userId) {
  cardShow.value = false
  like(userId)
}

function onChat(item) {
  if (isRealSessionId(item.sessionId)) {
    router.push(`/chat/${item.sessionId}`)
    return
  }
  const thread = ensureLocalThread(item)
  router.push(`/chat/${thread.sessionId}`)
}

function onTransfer(item) {
  router.push({
    path: '/transfer',
    query: { payeeId: String(item.userId), payeeName: item.nickname, scene: 1 }
  })
}

function onLocate() {  if (!/^\d{6}$/.test(cityCode.value)) {
    showToast('请先选择具体城市再上报定位')
    return
  }
  if (!navigator.geolocation) {
    showToast('当前浏览器不支持定位')
    return
  }
  locating.value = true
  navigator.geolocation.getCurrentPosition(
    async (position) => {
      try {
        await reportLocation({
          longitude: position.coords.longitude,
          latitude: position.coords.latitude,
          cityCode: cityCode.value
        })
        located.value = true
        showToast('定位已上报')
        refreshCurrent()
      } catch (e) {
        showToast(e.message)
      } finally {
        locating.value = false
      }
    },
    (error) => {
      locating.value = false
      showToast(`定位失败：${error.message}`)
    },
    { timeout: 10000, enableHighAccuracy: true }
  )
}

const TAB_VALUES = TABS.map((item) => item.value)

function syncTabFromQuery(value) {
  const next = String(value || '')
  if (!TAB_VALUES.includes(next) || next === tab.value) return
  tab.value = next
  if (next === 'match' && !candidates.value.length) loadMatchCandidates()
}

watch(() => route.query.tab, syncTabFromQuery)

onMounted(async () => {
  syncTabFromQuery(route.query.tab)
  // 先把"我"按当前城市中心落位：附近列表要用我的坐标当圆心，没上报过就永远是空
  try {
    await reportCityCenter(cityCode.value)
    nearbyListRef.value?.refresh?.()
  } catch (e) {
    // 定位失败不影响其它统计，用户也可以手动点定位
  }
  // 顶部统计先填上搭子数，避免首屏长期显示占位横线
  try {
    const page = await myMatches({ size: 50 })
    friendCount.value = (page?.list || []).length
  } catch (e) {
    friendCount.value = 0
  }
})
</script>

<style scoped>
.social {
  background:
    radial-gradient(70% 26% at 100% 0%, rgba(122, 75, 207, 0.08), transparent 62%),
    linear-gradient(180deg, #fbfbfc 0%, #f5f6f8 26%, #f5f6f8 100%);
}

.social__nav-link {
  font-size: 13px;
  color: var(--mida-primary);
}

/* Hero */
.social__hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 20px 6px;
}

.social__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 0 0 8px;
  font-size: 12px;
  color: #6a45cc;
}

.social__hero-text h1 {
  margin: 0;
  font-size: 23px;
  letter-spacing: 0.2px;
}

.social__sub {
  margin: 8px 0 0;
  max-width: 620px;
  font-size: 13px;
  line-height: 1.65;
  color: var(--mida-text-weak);
}

.social__stats {
  display: flex;
  gap: 8px;
}

.social__stats div {
  min-width: 76px;
  padding: 10px 12px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid rgba(122, 75, 207, 0.12);
  text-align: center;
}

.social__stats strong {
  display: block;
  font-size: 18px;
  color: #5b39b8;
}

.social__stats span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

/* Tabs */
.social__tabs {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 14px 20px 0;
}

.social__tabs > button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 36px;
  padding: 0 16px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 11px;
  background: #fff;
  color: #4e5969;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.16s ease;
}

.social__tabs > button:hover {
  color: #5b39b8;
  border-color: rgba(122, 75, 207, 0.3);
}

.social__tabs > button.is-active {
  background: linear-gradient(135deg, #9c7bf0, #6a45cc);
  border-color: transparent;
  color: #fff;
  box-shadow: 0 8px 18px rgba(106, 69, 204, 0.24);
}

.social__filter-toggle {
  display: none;
  margin-left: auto;
}

/* Body */
.social__body {
  display: block;
  padding: 12px 0 0;
}

.social__filters {
  display: none;
  padding: 0 20px 4px;
}

.social__filters.is-open {
  display: block;
}

.filter-block {
  padding: 10px 0;
}

.filter-title {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--mida-text-weak);
  letter-spacing: 0.4px;
}

.filter-city {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 100%;
  height: 38px;
  padding: 0 12px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 11px;
  background: #fff;
  font-size: 13px;
  color: var(--mida-text);
  font-family: inherit;
  cursor: pointer;
}

.filter-city > .van-icon:first-child {
  color: #6a45cc;
}

.filter-city__caret {
  margin-left: auto;
  color: var(--mida-text-weak) !important;
  font-size: 11px !important;
}

.filter-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.filter-chips button {
  height: 32px;
  padding: 0 14px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 999px;
  background: #fff;
  color: #4e5969;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}

.filter-chips button.is-active {
  border-color: transparent;
  background: #6a45cc;
  color: #fff;
  box-shadow: 0 6px 14px rgba(106, 69, 204, 0.24);
}

.filter-tip {
  margin: 8px 0 0;
  line-height: 1.6;
}

.social__content {
  padding: 0 20px 96px;
}

.social__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 4px 0 10px;
}

.social__count {
  font-size: 12px;
  color: var(--mida-text-weak);
}

.social__refresh {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 11px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 9px;
  background: #fff;
  color: #626a75;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

/* 附近的人 */
.person-card {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 16px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.05);
  box-shadow: 0 6px 20px rgba(31, 35, 41, 0.05);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.person-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 14px 30px rgba(31, 35, 41, 0.1);
}

.person-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.person-card__id {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.person-card__id strong {
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.person-card__id span {
  font-size: 11.5px;
  color: var(--mida-text-weak);
}

.person-card__level {
  flex: none;
  padding: 2px 7px;
  border-radius: 999px;
  background: #f3eeff;
  color: #6a45cc;
  font-size: 10.5px;
}

.person-card__sign {
  flex: 1;
  margin: 12px 0 0;
  min-height: 38px;
  font-size: 12.5px;
  line-height: 1.55;
  color: #4e5969;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.person-card__foot {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.person-card__ghost,
.person-card__primary {
  flex: 1;
  height: 34px;
  border-radius: 10px;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}

.person-card__ghost {
  border: 1px solid rgba(31, 35, 41, 0.09);
  background: #fff;
  color: #4e5969;
}

.person-card__primary {
  border: none;
  background: linear-gradient(135deg, #9c7bf0, #6a45cc);
  color: #fff;
  box-shadow: 0 6px 14px rgba(106, 69, 204, 0.22);
}

.person-card__primary.is-done {
  background: #f2f3f5;
  color: #86909c;
  box-shadow: none;
  cursor: default;
}

/* 滑卡 */
.match {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 18px 0 0;
}

.match__card {
  width: 100%;
  max-width: 420px;
  padding: 30px 24px 24px;
  border-radius: 22px;
  background: linear-gradient(170deg, #ffffff 0%, #faf7ff 100%);
  border: 1px solid rgba(122, 75, 207, 0.14);
  box-shadow: 0 18px 44px rgba(60, 40, 120, 0.1);
  text-align: center;
}

.match__card h2 {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin: 14px 0 0;
  font-size: 18px;
}

.match__level {
  padding: 2px 7px;
  border-radius: 999px;
  background: #f3eeff;
  color: #6a45cc;
  font-size: 10.5px;
  font-weight: 500;
}

.match__meta {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--mida-text-weak);
}

.match__sign {
  margin: 16px 0 0;
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.05);
  font-size: 13.5px;
  line-height: 1.7;
  color: #4e5969;
  min-height: 68px;
}

.match__quota {
  margin: 12px 0 0;
}

.match__actions {
  display: flex;
  gap: 12px;
  width: 100%;
  max-width: 420px;
  margin-top: 16px;
}

.match__skip,
.match__like {
  flex: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 46px;
  border-radius: 14px;
  font-size: 14px;
  font-family: inherit;
  cursor: pointer;
}

.match__skip {
  border: 1px solid rgba(31, 35, 41, 0.09);
  background: #fff;
  color: #4e5969;
}

.match__like {
  border: none;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  box-shadow: 0 10px 22px rgba(244, 81, 30, 0.26);
}

.match__detail {
  margin-top: 10px;
  border: none;
  background: transparent;
  color: #6a45cc;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}

/* 我的搭子 */
.friend-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 14px;
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.05);
  box-shadow: 0 4px 14px rgba(31, 35, 41, 0.04);
}

.friend-row__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.friend-row__main strong {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.friend-row__level {
  padding: 1px 6px;
  border-radius: 999px;
  background: #f3eeff;
  color: #6a45cc;
  font-size: 10px;
  font-weight: 500;
}

.friend-row__sub {
  font-size: 11.5px;
  color: var(--mida-text-weak);
}

.friend-row__ghost,
.friend-row__primary {
  flex: none;
  height: 32px;
  padding: 0 13px;
  border-radius: 10px;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}

.friend-row__ghost {
  border: 1px solid rgba(31, 35, 41, 0.09);
  background: #fff;
  color: #4e5969;
}

.friend-row__primary {
  border: none;
  background: var(--mida-primary);
  color: #fff;
}

@media (max-width: 720px) {
  .social__hero {
    flex-direction: column;
    align-items: stretch;
    gap: 14px;
    padding: 16px 14px 2px;
  }

  .social__hero-text h1 {
    font-size: 19px;
  }

  .social__stats div {
    flex: 1;
  }

  .social__tabs,
  .social__filters,
  .social__content {
    padding-left: 14px;
    padding-right: 14px;
  }

  .social__filter-toggle {
    display: inline-flex;
  }

  .social__tabs {
    flex-wrap: wrap;
  }

  .social__tabs > button {
    padding: 0 11px;
    font-size: 12.5px;
    white-space: nowrap;
    flex: none;
  }
}

/* 桌面端：左侧筛选栏 + 右侧内容 */
@media (min-width: 1024px) {
  .social__hero {
    padding: 26px 28px 4px;
  }

  .social__hero-text h1 {
    font-size: 26px;
  }

  .social__tabs {
    padding: 16px 28px 0;
  }

  .social__body {
    display: grid;
    grid-template-columns: 244px minmax(0, 1fr);
    gap: 20px;
    padding: 12px 28px 40px;
    align-items: start;
  }

  .social__body--wide {
    grid-template-columns: minmax(0, 1fr);
  }

  .social__filters {
    display: block;
    position: sticky;
    top: 78px;
    padding: 16px;
    border-radius: 16px;
    background: #fff;
    border: 1px solid rgba(31, 35, 41, 0.05);
    box-shadow: 0 6px 20px rgba(31, 35, 41, 0.05);
  }

  .social__content {
    padding: 0;
  }

  .filter-block:first-child {
    padding-top: 0;
  }
}
</style>
