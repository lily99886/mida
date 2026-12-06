<template>
  <div class="page nearby">
    <van-nav-bar title="附近的人" fixed placeholder>
      <template #right>
        <span class="nearby__link" @click="router.push('/swipe')">去滑动</span>
      </template>
    </van-nav-bar>

    <div class="section">
      <div class="card">
        <div class="nearby__row">
          <div class="nearby__city" @click="cityPicker = true">
            <van-icon name="location-o" />
            <span>{{ cityLabel }}</span>
            <van-icon name="arrow-down" class="nearby__caret" />
          </div>
          <van-button size="small" type="primary" :loading="locating" @click="onLocate">
            {{ located ? '重新定位' : '上报定位' }}
          </van-button>
        </div>
        <div class="nearby__row">
          <span class="muted">性别</span>
          <van-radio-group v-model="gender" direction="horizontal" @change="onFilterChange">
            <van-radio :name="0">不限</van-radio>
            <van-radio :name="1">男生</van-radio>
            <van-radio :name="2">女生</van-radio>
          </van-radio-group>
        </div>
        <div class="nearby__row">
          <span class="muted">搜索半径</span>
          <van-radio-group v-model="radius" direction="horizontal" @change="onFilterChange">
            <van-radio :name="1000">1km</van-radio>
            <van-radio :name="3000">3km</van-radio>
            <van-radio :name="10000">10km</van-radio>
          </van-radio-group>
        </div>
        <div class="muted nearby__tip">定位每 30 秒最多上报一次；距离为后端模糊化结果，不返回精确坐标。</div>
      </div>
    </div>

    <div class="section">
      <CursorList
        ref="listRef"
        :fetcher="fetchPage"
        row-key="userId"
        empty-text="附近暂时没有人，先上报定位或扩大半径"
      >
        <template #item="{ item }">
          <div class="card nearby-card">
            <UserAvatar
              :src="item.avatarUrl || ''"
              :name="item.nickname || '觅'"
              :size="48"
              @click="openCard(item)"
            />
            <div class="nearby-card__main" @click="openCard(item)">
              <div class="nearby-card__name">
                {{ item.nickname || item.userId }}
                <van-tag size="mini" plain type="primary">L{{ item.authLevel }}</van-tag>
              </div>
              <div class="muted">
                {{ genderText(item.gender) }} · {{ item.distance || '附近' }}
              </div>
              <div v-if="item.signature" class="nearby-card__sign">{{ item.signature }}</div>
            </div>
            <van-button size="mini" plain type="primary" :loading="liking === item.userId" @click="onLike(item)">
              加搭子
            </van-button>
          </div>
        </template>
      </CursorList>
    </div>

    <TabBar />

    <CityPicker v-model:show="cityPicker" :value="cityCode" @select="onSelectCity" />
    <UserCardPopup v-model:show="cardShow" :user-id="cardUserId" @swipe="onCardSwipe" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showDialog, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import CityPicker from '@/components/CityPicker.vue'
import TabBar from '@/components/TabBar.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import UserCardPopup from '@/components/UserCardPopup.vue'
import { nearbyUsers, reportLocation, swipe } from '@/api/match'
import { addFriendRequest } from '@/utils/friendRequests'
import { cityNameOf } from '@/constants/regions'
import { cityCenterOf } from '@/constants/cities'

const router = useRouter()
const cityCode = ref('513401')
const cityPicker = ref(false)
const radius = ref(3000)
const gender = ref(0)
const locating = ref(false)
const located = ref(false)
const liking = ref('')
const listRef = ref(null)
const cardShow = ref(false)
const cardUserId = ref('')

const GENDER = { 1: '男', 2: '女', 0: '未设置' }
const cityLabel = computed(() => cityNameOf(cityCode.value))

function genderText(genderValue) {
  return GENDER[Number(genderValue)] || '未设置'
}

function fetchPage({ cursor, size }) {
  return nearbyUsers({
    radius: radius.value,
    gender: gender.value || undefined,
    cityCode: cityCode.value || '513401',
    cursor,
    size
  })
}

function onFilterChange() {
  listRef.value?.refresh()
}

/**
 * 按所选城市的中心坐标上报定位。
 * 附近列表是以"我上次上报的坐标"为圆心、在 geo:online:<cityCode> 里做半径查询，
 * 所以城市和坐标必须是同一个地方；浏览器定位在本机（比如在深圳）却选了西昌时，
 * 坐标会写进西昌的 GEO，距离算出几千公里，一个都搜不到。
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
  // 切到具体城市就直接落到该城市中心，换个城市立刻能看到那座城市的人
  if (code) {
    try {
      await reportCityCenter(code)
      showToast(`已定位到${cityNameOf(code)}`)
    } catch (e) {
      // 上报失败也让列表刷新，至少能看到服务端已有数据
    }
  }
  listRef.value?.refresh?.()
}

function openCard(item) {
  cardUserId.value = String(item.userId)
  cardShow.value = true
}

async function like(targetId, nickname = '') {
  liking.value = String(targetId)
  try {
    const data = await swipe({ targetId: String(targetId), action: 1 })
    if (data?.matched) {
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
      showToast('已发送搭子申请，等对方回应')
    }
  } catch (e) {
    // 错误提示已由请求层统一弹出
  } finally {
    liking.value = ''
  }
}

async function onLike(item) {
  await like(item.userId, item.nickname)
}

function onCardSwipe(userId) {
  cardShow.value = false
  like(userId)
}

async function onLocate() {
  if (!/^\d{6}$/.test(cityCode.value)) {
    showToast('请先选择具体城市再上报定位')
    return
  }
  locating.value = true
  try {
    // 已知城市中心就按中心定位（演示/联调最稳，不受浏览器权限和真实所在地影响）
    if (await reportCityCenter(cityCode.value)) {
      showToast(`定位已上报：${cityLabel.value}`)
      listRef.value?.refresh?.()
      return
    }
    // 没有中心坐标的城市才退回浏览器定位
    await locateByBrowser()
  } finally {
    locating.value = false
  }
}

function locateByBrowser() {
  return new Promise((resolve) => {
    if (!navigator.geolocation) {
      showToast('当前浏览器不支持定位')
      return resolve()
    }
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
          listRef.value?.refresh?.()
        } catch (e) {
          showToast(e.message)
        }
        resolve()
      },
      (error) => {
        showToast(`定位失败：${error.message}`)
        resolve()
      },
      { timeout: 10000, enableHighAccuracy: true }
    )
  })
}

// 首次进入先把"我"按当前城市中心落位，否则附近列表是空的（服务端要用我的坐标当圆心）
onMounted(async () => {
  try {
    await reportCityCenter(cityCode.value)
  } catch (e) {
    // 上报失败不影响列表展示，用户还可以手动点定位
  }
})
</script>

<style scoped>
.nearby__link {
  color: var(--mida-primary);
  font-size: 13px;
}

.nearby__row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  font-size: 13px;
}

.nearby__city {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  background: #f7f8fa;
  border-radius: 8px;
  font-size: 13px;
}

.nearby__caret {
  color: var(--mida-text-weak);
  font-size: 12px;
}

.nearby__tip {
  margin-top: 6px;
  line-height: 1.6;
}

.nearby-card {
  display: flex;
  align-items: center;
  gap: 12px;
}

.nearby-card__avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: #ffe7d9;
  color: #ff7a45;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
}

.nearby-card__main {
  flex: 1;
  min-width: 0;
}

.nearby-card__name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
}

.nearby-card__sign {
  margin-top: 4px;
  font-size: 12px;
  color: #4e5969;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
