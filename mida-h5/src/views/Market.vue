<template>
  <div class="page market">
    <van-nav-bar title="二手集市" left-arrow fixed placeholder @click-left="router.back()">
      <template #right>
        <span class="market__mine" @click="router.push('/market/orders?tab=items')">我的二手</span>
      </template>
    </van-nav-bar>

    <header class="market__hero">
      <div class="market__hero-text">
        <p class="market__eyebrow"><van-icon name="shop-o" /> 二手集市</p>
        <h1>把闲置交给下一个需要的人</h1>
        <p class="market__sub">
          同校面交更放心；拍下后资金由平台托管，确认收货才结算给卖家。
        </p>
      </div>
      <div class="market__hero-actions">
        <button type="button" class="market__btn market__btn--primary" @click="onPublish">
          <van-icon name="plus" />
          卖闲置
        </button>
        <button type="button" class="market__btn" @click="router.push('/market/orders')">
          <van-icon name="orders-o" />
          我的订单
        </button>
      </div>
    </header>

    <div class="market__body">
      <aside class="market__filters">
        <van-search
          v-model="keyword"
          shape="round"
          placeholder="搜教材、数码、运动装备"
          background="transparent"
          @search="refresh"
          @clear="refresh"
        />

        <div class="market__filter-block">
          <p class="filter-title">分类</p>
          <div class="market__cats">
            <button
              type="button"
              class="market__chip"
              :class="{ 'market__chip--active': !category }"
              @click="setCategory('')"
            >
              全部
            </button>
            <button
              v-for="item in categories"
              :key="item"
              type="button"
              class="market__chip"
              :class="{ 'market__chip--active': category === item }"
              @click="setCategory(item)"
            >
              <van-icon :name="themeOf(item).icon" />
              {{ item }}
            </button>
          </div>
        </div>

        <div class="market__filter-block">
          <p class="filter-title">交易城市</p>
          <button type="button" class="market__city" @click="cityPicker = true">
            <van-icon name="location-o" />
            <span>{{ cityLabel }}</span>
            <van-icon name="arrow-down" class="market__city-caret" />
          </button>
        </div>

        <div class="market__filter-block">
          <p class="filter-title">排序</p>
          <div class="market__sorts">
            <button
              v-for="item in SORTS"
              :key="item.value"
              type="button"
              :class="{ 'is-active': sort === item.value }"
              @click="setSort(item.value)"
            >
              {{ item.label }}
            </button>
          </div>
        </div>

        <p class="muted market__tip">同城闲置 · 支持面交，验货后再确认收货。</p>
      </aside>

      <main class="market__main">
        <div class="market__toolbar">
          <div class="market__toolbar-text">
            <strong>{{ headline }}</strong>
            <span class="muted">{{ cityLabel }} · {{ sortLabel }}</span>
          </div>
          <button type="button" class="market__refresh" @click="refresh">
            <van-icon name="replay" />
            刷新
          </button>
        </div>

        <CursorList
          ref="listRef"
          :fetcher="fetchPage"
          row-key="itemId"
          :columns="3"
          empty-text="没有搜到闲置，换个关键词或分类看看"
        >
          <template #empty>
            <button type="button" class="market__empty-cta" @click="onPublish">发布第一件闲置</button>
          </template>
          <template #item="{ item }">
            <article class="card market-card" @click="router.push(`/market/${item.itemId}`)">
              <div
                class="market-card__cover"
                :style="{ background: themeOf(item.category).background, color: themeOf(item.category).color }"
              >
                <img v-if="item.imageUrl" :src="item.imageUrl" :alt="item.title" />
                <van-icon v-else :name="themeOf(item.category).icon" class="market-card__icon" />
                <span class="market-card__condition">{{ item.condition }}</span>
                <span class="market-card__views">{{ item.viewCount || 0 }} 浏览</span>
              </div>
              <div class="market-card__main">
                <div class="market-card__title">{{ item.title }}</div>
                <div class="market-card__price">
                  <strong>¥{{ item.price }}</strong>
                  <span v-if="Number(item.originalPrice)">¥{{ item.originalPrice }}</span>
                </div>
                <div class="market-card__meta">
                  <span><van-icon name="user-o" />{{ item.sellerName || '同学' }}</span>
                  <span><van-icon name="location-o" />{{ cityText(item.cityCode) }}</span>
                </div>
              </div>
            </article>
          </template>
        </CursorList>
      </main>
    </div>

    <CityPicker v-model:show="cityPicker" :value="cityCode" @select="onSelectCity" />
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import CityPicker from '@/components/CityPicker.vue'
import { listSecondhandItems } from '@/api/secondhand'
import { SECONDHAND_CATEGORIES, categoryTheme } from '@/constants/secondhand'
import { ALL_CITIES, cityNameOf } from '@/constants/regions'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
const categories = SECONDHAND_CATEGORIES
const SORTS = [
  { value: 'latest', label: '最新' },
  { value: 'price_asc', label: '价格低' },
  { value: 'price_desc', label: '价格高' }
]
const category = ref('')
const keyword = ref('')
const sort = ref('latest')
const cityCode = ref('')
const cityPicker = ref(false)
const listRef = ref(null)

const cityLabel = computed(() => cityNameOf(cityCode.value))
const sortLabel = computed(() => SORTS.find((item) => item.value === sort.value)?.label || '最新')
const headline = computed(() => (category.value ? `${category.value} · 在售闲置` : '全部在售闲置'))

function themeOf(value) {
  return categoryTheme(value)
}

function cityText(code) {
  if (!code) return '同城'
  const city = ALL_CITIES.find((item) => item.code === String(code))
  return city ? city.name : '其他城市'
}

function fetchPage({ cursor, size }) {
  return listSecondhandItems({
    cursor,
    size,
    category: category.value || undefined,
    keyword: keyword.value.trim() || undefined,
    cityCode: cityCode.value || undefined,
    sort: sort.value
  })
}

function refresh() {
  listRef.value?.refresh()
}

function setCategory(value) {
  if (!value) {
    category.value = ''
    refresh()
    return
  }
  category.value = category.value === value ? '' : value
  refresh()
}

function setSort(value) {
  sort.value = value
  refresh()
}

function onSelectCity({ code }) {
  cityCode.value = code
  refresh()
}

async function onPublish() {
  // 管理员刚审核通过时前端 profile 还是旧的，直接看缓存会误拦「需要 L2」
  if (!(await userStore.ensureLevel(2))) {
    showToast('发布闲置需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: '/market/publish' } })
    return
  }
  router.push('/market/publish')
}
</script>

<style scoped>
.market {
  background:
    radial-gradient(70% 24% at 100% 0%, rgba(255, 122, 69, 0.09), transparent 62%),
    linear-gradient(180deg, #fbfbfc 0%, #f5f6f8 24%, #f5f6f8 100%);
}

.market__mine {
  font-size: 13px;
  color: var(--mida-primary);
}

/* Hero */
.market__hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
  padding: 20px 20px 4px;
}

.market__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--mida-primary-deep);
}

.market__hero-text h1 {
  margin: 0;
  font-size: 23px;
  letter-spacing: 0.2px;
}

.market__sub {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--mida-text-weak);
}

.market__hero-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.market__btn {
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
  transition: transform 0.16s ease, box-shadow 0.16s ease;
}

.market__btn:hover {
  transform: translateY(-1px);
  box-shadow: 0 8px 18px rgba(31, 35, 41, 0.08);
}

.market__btn--primary {
  border-color: transparent;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
  box-shadow: 0 10px 22px rgba(244, 81, 30, 0.26);
}

/* 主体 */
.market__body {
  padding: 8px 20px 96px;
}

.market__filters {
  padding: 12px 0 4px;
}

.market__filters :deep(.van-search) {
  padding: 0 0 10px;
}

.market__filters :deep(.van-search__content) {
  background: #fff;
  border: 1px solid rgba(31, 35, 41, 0.06);
}

.market__filter-block {
  padding: 8px 0;
}

.filter-title {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--mida-text-weak);
  letter-spacing: 0.4px;
}

.market__cats {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.market__chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  padding: 6px 13px;
  border-radius: 999px;
  background: #fff;
  color: #4e5969;
  font-size: 12px;
  line-height: 1.2;
  font-family: inherit;
  cursor: pointer;
  transition: all 0.16s ease;
}

.market__chip:hover {
  border-color: rgba(255, 122, 69, 0.3);
  color: var(--mida-primary-deep);
}

.market__chip--active {
  background: var(--mida-primary);
  border-color: transparent;
  color: #fff;
  box-shadow: 0 6px 14px rgba(255, 106, 53, 0.24);
}

.market__chip--active:hover {
  color: #fff;
}

.market__city {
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

.market__city > .van-icon:first-child {
  color: var(--mida-primary);
}

.market__city-caret {
  margin-left: auto;
  color: var(--mida-text-weak) !important;
  font-size: 11px !important;
}

.market__sorts {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.market__sorts button {
  height: 30px;
  padding: 0 12px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 9px;
  background: #fff;
  color: #626a75;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.market__sorts button.is-active {
  border-color: transparent;
  background: var(--mida-primary-soft);
  color: var(--mida-primary-deep);
  font-weight: 600;
}

.market__tip {
  margin: 10px 0 0;
  line-height: 1.6;
}

.market__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 6px 0 10px;
}

.market__toolbar-text {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.market__toolbar-text strong {
  font-size: 15px;
}

.market__toolbar-text span {
  font-size: 12px;
}

.market__refresh {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 32px;
  padding: 0 12px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 9px;
  background: #fff;
  color: #626a75;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.market__empty-cta {
  margin-top: 6px;
  height: 34px;
  padding: 0 16px;
  border: none;
  border-radius: 10px;
  background: var(--mida-primary);
  color: #fff;
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}

/* 商品卡 */
.market-card {
  display: flex;
  flex-direction: column;
  padding: 8px;
  overflow: hidden;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.market-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 14px 30px rgba(31, 35, 41, 0.1);
}

.market-card__cover {
  position: relative;
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: 11px;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.market-card__cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.market-card__icon {
  font-size: 38px;
  opacity: 0.8;
}

.market-card__condition {
  position: absolute;
  left: 7px;
  top: 7px;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10px;
  color: #fff;
  background: rgba(0, 0, 0, 0.3);
}

.market-card__views {
  position: absolute;
  right: 7px;
  bottom: 7px;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10px;
  color: #fff;
  background: rgba(0, 0, 0, 0.28);
}

.market-card__main {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 9px 4px 3px;
}

.market-card__title {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.market-card__price {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.market-card__price strong {
  color: #e8590c;
  font-size: 17px;
}

.market-card__price span {
  color: var(--mida-text-weak);
  font-size: 10px;
  text-decoration: line-through;
}

.market-card__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  font-size: 10.5px;
  color: var(--mida-text-weak);
}

.market-card__meta span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 720px) {
  .market__hero {
    flex-direction: column;
    align-items: stretch;
    gap: 14px;
    padding: 16px 14px 0;
  }

  .market__hero-text h1 {
    font-size: 19px;
  }

  .market__body {
    padding: 4px 14px 96px;
  }
}

/* 桌面端：左侧筛选栏 + 右侧商品栅格 */
@media (min-width: 1024px) {
  .market__hero {
    padding: 26px 28px 4px;
  }

  .market__hero-text h1 {
    font-size: 26px;
  }

  .market__body {
    display: grid;
    grid-template-columns: 248px minmax(0, 1fr);
    gap: 20px;
    padding: 14px 28px 48px;
    align-items: start;
  }

  .market__filters {
    position: sticky;
    top: 78px;
    padding: 16px;
    border-radius: 16px;
    background: #fff;
    border: 1px solid rgba(31, 35, 41, 0.05);
    box-shadow: 0 6px 20px rgba(31, 35, 41, 0.05);
  }

  .market__cats {
    flex-direction: column;
    align-items: stretch;
  }

  .market__chip {
    justify-content: flex-start;
    padding: 8px 12px;
  }

  .market__sorts {
    flex-direction: column;
  }

  .market__sorts button {
    text-align: left;
  }

  .market__toolbar {
    padding: 0 0 12px;
  }
}
</style>
