<template>
  <div class="page market-orders">
    <van-nav-bar title="我的二手" left-arrow fixed placeholder @click-left="router.back()" />

    <van-tabs v-model:active="tab" sticky offset-top="46" @change="onTabChange">
      <van-tab title="我买到的" name="buy">
        <div v-if="tab === 'buy'" class="section">
          <CursorList
            ref="buyRef"
            :fetcher="fetchBuyOrders"
            row-key="orderNo"
            empty-text="还没有买过二手，去市场逛逛"
          >
            <template #item="{ item }">
              <div class="card order-card">
                <div class="order-card__head">
                  <span class="order-card__no">{{ item.orderNo }}</span>
                  <van-tag :color="statusColor(item.status)" plain>{{ statusText(item.status) }}</van-tag>
                </div>
                <div class="order-card__goods">
                  <van-image
                    v-if="item.itemCover"
                    :src="item.itemCover"
                    width="56"
                    height="56"
                    radius="8"
                    fit="cover"
                  />
                  <div class="order-card__goods-text">
                    <div class="order-card__title" @click="router.push(`/market/${item.itemId}`)">
                      {{ item.itemTitle }}
                    </div>
                    <div class="order-card__meta">
                      <span>卖家 {{ item.sellerName || '闲友' }}</span>
                      <span>{{ shortTime(item.createdAt) }}</span>
                    </div>
                  </div>
                </div>
                <p v-if="item.trackingNo" class="order-card__ship">
                  {{ item.shipCompany }} · {{ item.trackingNo }}
                </p>
                <div class="order-card__foot">
                  <div class="order-card__amount amount">¥{{ item.amount }}</div>
                  <div class="order-card__actions">
                    <van-button
                      v-if="Number(item.status) === 1"
                      size="small"
                      plain
                      round
                      @click="onCancel(item)"
                    >
                      取消
                    </van-button>
                    <van-button
                      v-if="Number(item.status) === 1"
                      size="small"
                      type="primary"
                      round
                      :loading="acting === item.orderNo"
                      @click="onPay(item)"
                    >
                      去支付
                    </van-button>
                    <van-button
                      v-if="Number(item.status) === 3"
                      size="small"
                      plain
                      round
                      @click="openTracks(item)"
                    >
                      查看物流
                    </van-button>
                    <van-button
                      v-if="Number(item.status) === 3"
                      size="small"
                      type="primary"
                      round
                      :loading="acting === item.orderNo"
                      @click="onReceipt(item)"
                    >
                      确认收货
                    </van-button>
                    <van-button
                      v-if="Number(item.status) === 4"
                      size="small"
                      plain
                      round
                      @click="openTracks(item)"
                    >
                      查看进度
                    </van-button>
                    <span v-if="Number(item.status) === 2" class="muted">等卖家发货</span>
                    <span v-else-if="item.rawStatus === 5" class="muted">
                      {{ Number(item.deliveryType) === 2 ? '卖家已面交，待确认收货' : '卖家已发货，待确认收货' }}
                    </span>
                  </div>
                </div>
              </div>
            </template>
          </CursorList>
        </div>
      </van-tab>

      <van-tab title="我卖出的" name="sell">
        <div v-if="tab === 'sell'" class="section">
          <div class="sell-head">
            <span class="muted">
              {{ toShipCount > 0 ? `有 ${toShipCount} 笔已卖出待发货` : '买家付款后会出现在这里，需要你发货' }}
            </span>
          </div>
          <div class="order-filters">
            <button
              v-for="option in sellFilters"
              :key="option.label"
              type="button"
              class="order-filters__item"
              :class="{ 'order-filters__item--active': sellFilter === option.value }"
              @click="onSellFilter(option.value)"
            >
              {{ option.label }}
            </button>
          </div>
          <CursorList
            ref="sellRef"
            :fetcher="fetchSellOrders"
            row-key="orderNo"
            empty-text="还没有卖出记录，发布闲置后等买家"
          >
            <template #item="{ item }">
              <div class="card order-card">
                <div class="order-card__head">
                  <span class="order-card__no">{{ item.orderNo }}</span>
                  <van-tag :color="statusColor(item.status)" plain>{{ statusText(item.status) }}</van-tag>
                </div>
                <div class="order-card__goods">
                  <van-image
                    v-if="item.itemCover"
                    :src="item.itemCover"
                    width="56"
                    height="56"
                    radius="8"
                    fit="cover"
                  />
                  <div class="order-card__goods-text">
                    <div class="order-card__title">{{ item.itemTitle }}</div>
                    <div class="order-card__meta">
                      <span>买家 {{ item.buyerName || '闲友' }}</span>
                      <span>{{ shortTime(item.createdAt) }}</span>
                    </div>
                  </div>
                </div>
                <p v-if="item.trackingNo" class="order-card__ship">
                  {{ item.shipCompany }} · {{ item.trackingNo }}
                </p>
                <div class="order-card__foot">
                  <div class="order-card__amount amount">¥{{ item.amount }}</div>
                  <div class="order-card__actions">
                    <van-button
                      v-if="item.rawStatus === 1"
                      size="small"
                      type="primary"
                      round
                      :loading="acting === item.orderNo"
                      @click="onShip(item)"
                    >
                      去发货
                    </van-button>
                    <van-button
                      v-if="item.rawStatus !== 0"
                      size="small"
                      plain
                      round
                      @click="openTracks(item)"
                    >
                      查看进度
                    </van-button>
                    <span v-if="item.rawStatus === 5" class="muted">等买家收货</span>
                    <span v-else-if="item.rawStatus === 2" class="muted">交易完成</span>
                    <span v-else-if="item.rawStatus === 0" class="muted">等买家付款</span>
                  </div>
                </div>
              </div>
            </template>
          </CursorList>
        </div>
      </van-tab>

      <van-tab title="我发布的" name="items">
        <div v-if="tab === 'items'" class="section">
          <div class="items-head">
            <span class="muted">审批中 / 已驳回 / 在售 / 已售出 / 已下架都在这里</span>
            <van-button size="small" type="primary" plain round @click="router.push('/market/publish')">
              发布新闲置
            </van-button>
          </div>
          <CursorList
            ref="itemRef"
            :fetcher="fetchMyItems"
            row-key="itemId"
            empty-text="还没有发布过闲置"
          >
            <template #item="{ item }">
              <div class="card order-card">
                <div class="order-card__head">
                  <span class="order-card__no">{{ item.category }} · {{ item.condition }}</span>
                  <van-tag v-if="Number(item.auditStatus) === 0" color="#ff7d00" plain>审批中</van-tag>
                  <van-tag v-else-if="Number(item.auditStatus) === 2" color="#f53f3f" plain>已驳回</van-tag>
                  <van-tag v-else :color="itemStatusColor(item.status)" plain>{{ itemStatusText(item.status) }}</van-tag>
                </div>
                <div class="order-card__title" @click="router.push(`/market/${item.itemId}`)">
                  {{ item.title }}
                </div>
                <p v-if="Number(item.auditStatus) === 2 && item.rejectReason" class="order-card__reject">
                  驳回原因：{{ item.rejectReason }}
                </p>
                <p v-else-if="Number(item.auditStatus) === 0" class="muted order-card__reject">
                  已提交，管理员审核通过后才对外展示，期间不能被下单。
                </p>
                <div class="order-card__meta">
                  <span>{{ item.viewCount || 0 }} 人看过</span>
                  <span>{{ shortTime(item.createdAt) }}</span>
                </div>
                <div class="order-card__foot">
                  <div class="order-card__amount amount">¥{{ item.price }}</div>
                  <div class="order-card__actions">
                    <van-button
                      v-if="Number(item.auditStatus) === 2"
                      size="small"
                      type="primary"
                      plain
                      round
                      @click="router.push(`/market/publish?edit=${item.itemId}`)"
                    >
                      修改重提
                    </van-button>
                    <van-button
                      v-else-if="Number(item.auditStatus) === 0"
                      size="small"
                      plain
                      round
                      @click="router.push(`/market/publish?edit=${item.itemId}`)"
                    >
                      修改
                    </van-button>
                    <van-button
                      v-if="Number(item.auditStatus) === 1 && Number(item.status) === 1"
                      size="small"
                      plain
                      round
                      :loading="acting === item.itemId"
                      @click="onToggleItem(item, 3)"
                    >
                      下架
                    </van-button>
                    <van-button
                      v-if="Number(item.auditStatus) === 1 && Number(item.status) === 3"
                      size="small"
                      type="primary"
                      plain
                      round
                      :loading="acting === item.itemId"
                      @click="onToggleItem(item, 1)"
                    >
                      重新上架
                    </van-button>
                    <span v-if="Number(item.status) === 2" class="muted">已售出</span>
                  </div>
                </div>
              </div>
            </template>
          </CursorList>
        </div>
      </van-tab>
    </van-tabs>

    <PayPasswordDialog
      v-model:show="payDialogShow"
      title="闲置支付密码"
      :amount="payingOrder?.amount"
      tip="付款后资金由平台托管，确认收货后结算给卖家；订单 3 分钟内未支付会自动关闭。"
      @confirm="onPayConfirm"
    />

    <van-popup v-model:show="shipShow" position="bottom" round>
      <div class="ship-form">
        <div class="ship-form__head">
          <h3>填写发货信息</h3>
          <span class="muted">{{ shipOrder?.itemTitle }} · ¥{{ shipOrder?.amount }}</span>
        </div>
        <van-radio-group v-model="shipForm.deliveryType" class="ship-form__types">
          <van-radio v-for="option in SECONDHAND_DELIVERY_TYPES" :key="option.value" :name="option.value">
            {{ option.label }}
          </van-radio>
        </van-radio-group>
        <p class="muted ship-form__tip">{{ deliveryTip }}</p>

        <template v-if="shipForm.deliveryType === 1">
          <van-field
            v-model="shipForm.shipCompany"
            label="物流公司"
            placeholder="如 顺丰速运"
            maxlength="32"
            clearable
          />
          <div class="ship-form__chips">
            <button
              v-for="company in SECONDHAND_SHIP_COMPANIES"
              :key="company"
              type="button"
              class="ship-form__chip"
              :class="{ 'ship-form__chip--active': shipForm.shipCompany === company }"
              @click="shipForm.shipCompany = company"
            >
              {{ company }}
            </button>
          </div>
          <van-field
            v-model="shipForm.trackingNo"
            label="运单号"
            placeholder="请填写快递单号，买家可跟踪"
            maxlength="64"
            clearable
          />
        </template>

        <van-button
          block
          type="primary"
          round
          class="ship-form__submit"
          :loading="shipSubmitting"
          @click="submitShip"
        >
          提交发货
        </van-button>
        <p class="muted ship-form__note">提交后买家会收到「卖家已发货」消息，并可查看物流进度。</p>
      </div>
    </van-popup>

    <OrderLogisticsSheet v-model:show="tracksShow" :order="trackingOrder" />
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import PayPasswordDialog from '@/components/PayPasswordDialog.vue'
import OrderLogisticsSheet from '@/components/OrderLogisticsSheet.vue'
import {
  cancelSecondhandOrder,
  confirmSecondhandOrder,
  getSecondhandToShipCount,
  listSecondhandItems,
  listSecondhandOrders,
  paySecondhandOrder,
  shipSecondhandOrder,
  updateSecondhandItem
} from '@/api/secondhand'
import {
  SECONDHAND_DELIVERY_TYPES,
  SECONDHAND_ITEM_STATUS,
  SECONDHAND_ORDER_STATUS,
  SECONDHAND_SHIP_COMPANIES,
  itemStatusColor,
  orderStatusColor
} from '@/constants/secondhand'
import { label as enumLabel } from '@/constants/enums'
import { toastPayFailure } from '@/utils/payError'

const route = useRoute()
const router = useRouter()
const tab = ref(['buy', 'sell', 'items'].includes(String(route.query.tab)) ? String(route.query.tab) : 'buy')
const buyRef = ref(null)
const sellRef = ref(null)
const itemRef = ref(null)
const acting = ref('')
const payDialogShow = ref(false)
const payingOrder = ref(null)
// 卖家发货：弹层 + 表单，快递必须填物流公司/运单号
const shipShow = ref(false)
const shipOrder = ref(null)
const shipSubmitting = ref(false)
const shipForm = reactive({ deliveryType: 1, shipCompany: '', trackingNo: '' })
// 物流进度弹层
const tracksShow = ref(false)
const trackingOrder = ref(null)
const toShipCount = ref(0)
// 卖家侧筛选（传后端状态，避免"先分页再过滤"把整页筛空）
const sellFilter = ref(null)
const sellFilters = [
  { label: '全部', value: null },
  { label: '待发货', value: 1 },
  { label: '待收货', value: 5 },
  { label: '已完成', value: 2 },
  { label: '待付款', value: 0 }
]

const deliveryTip = computed(() =>
  shipForm.deliveryType === 1
    ? '快递发货需填写物流公司与运单号，买家可在进度里看到单号'
    : '当面交付不需要运单号，提交后由买家确认收货'
)

function fetchBuyOrders({ cursor, size }) {
  return listSecondhandOrders({ cursor, size, role: 'buyer' })
}

function fetchSellOrders({ cursor, size }) {
  return listSecondhandOrders({ cursor, size, role: 'seller', status: sellFilter.value })
}

async function fetchMyItems({ cursor, size }) {
  // 后端支持 mine=1：直接按卖家过滤，不再拉全量后前端筛选
  return listSecondhandItems({ cursor, size, mine: true })
}

function onSellFilter(value) {
  if (sellFilter.value === value) return
  sellFilter.value = value
  sellRef.value?.refresh()
}

async function loadToShipCount() {
  try {
    toShipCount.value = await getSecondhandToShipCount()
  } catch (e) {
    toShipCount.value = 0
  }
}

onMounted(() => {
  loadToShipCount()
  startOrderSync()
  if (typeof document !== 'undefined') {
    document.addEventListener('visibilitychange', onVisible)
  }
})

onUnmounted(() => {
  stopOrderSync()
  if (typeof document !== 'undefined') {
    document.removeEventListener('visibilitychange', onVisible)
  }
})

/**
 * 交易状态同步：卖家在另一台设备点"已发货"后，买家停留在本页也应看到"待收货"，
 * 不需要手动下拉刷新。这里只做"就地合并状态"，不重置列表，避免打断阅读/翻页。
 */
let syncTimer = null

function stopOrderSync() {
  if (syncTimer) {
    clearInterval(syncTimer)
    syncTimer = null
  }
}

function startOrderSync() {
  stopOrderSync()
  syncTimer = setInterval(syncOrders, 15000)
}

async function syncOrders() {
  if (document.hidden) return
  if (!['buy', 'sell'].includes(tab.value)) return
  const role = tab.value === 'buy' ? 'buyer' : 'seller'
  const status = tab.value === 'sell' ? sellFilter.value : undefined
  try {
    const page = await listSecondhandOrders({ size: 20, role, status })
    const fresh = new Map((page?.list || []).map((order) => [order.orderNo, order]))
    const listRef = tab.value === 'buy' ? buyRef : sellRef
    listRef.value?.patchItem?.(
      (item) => fresh.has(item.orderNo) && fresh.get(item.orderNo).rawStatus !== item.rawStatus,
      (item) => fresh.get(item.orderNo)
    )
  } catch (e) {
    // 后台同步失败静默，用户手动下拉仍可刷新
  }
  loadToShipCount()
}

function onVisible() {
  if (document.hidden) return
  refreshCurrent()
  loadToShipCount()
}

function statusText(status) {
  return enumLabel(SECONDHAND_ORDER_STATUS, Number(status), '—')
}

function statusColor(status) {
  return orderStatusColor(status)
}

function itemStatusText(status) {
  return enumLabel(SECONDHAND_ITEM_STATUS, Number(status), '—')
}

function shortTime(value) {
  return value ? String(value).replace('T', ' ').slice(5, 16) : ''
}

function refreshCurrent() {
  const map = { buy: buyRef, sell: sellRef, items: itemRef }
  map[tab.value]?.value?.refresh()
}

function onTabChange() {
  refreshCurrent()
}

function onPay(order) {
  payingOrder.value = order
  payDialogShow.value = true
}

async function onPayConfirm(payPassword) {
  if (!payingOrder.value) return
  acting.value = payingOrder.value.orderNo
  try {
    await paySecondhandOrder(payingOrder.value.orderNo, payPassword)
    payDialogShow.value = false
    showSuccessToast('支付成功，等卖家发货')
    refreshCurrent()
  } catch (e) {
    toastPayFailure(e, e.message || '支付失败')
  } finally {
    acting.value = ''
  }
}

async function onCancel(order) {
  try {
    await showConfirmDialog({ title: '取消订单', message: '确定取消这笔待付款订单吗？' })
  } catch (e) {
    return
  }
  acting.value = order.orderNo
  try {
    await cancelSecondhandOrder(order.orderNo)
    showSuccessToast('订单已取消')
    refreshCurrent()
  } catch (e) {
    showToast(e.message || '取消失败')
  } finally {
    acting.value = ''
  }
}

/** 打开发货弹层：默认快递，回填已有物流信息（重复发货时能改单号） */
function onShip(order) {
  shipOrder.value = order
  shipForm.deliveryType = Number(order.deliveryType) === 2 ? 2 : 1
  shipForm.shipCompany = order.shipCompany || ''
  shipForm.trackingNo = order.trackingNo || ''
  shipShow.value = true
}

async function submitShip() {
  if (!shipOrder.value) return
  if (shipForm.deliveryType === 1) {
    if (!shipForm.shipCompany.trim()) {
      showToast('请填写或选择物流公司')
      return
    }
    if (!shipForm.trackingNo.trim()) {
      showToast('请填写运单号')
      return
    }
  }
  shipSubmitting.value = true
  try {
    await shipSecondhandOrder(shipOrder.value.orderNo, {
      deliveryType: shipForm.deliveryType,
      shipCompany: shipForm.shipCompany.trim(),
      trackingNo: shipForm.trackingNo.trim()
    })
    shipShow.value = false
    showSuccessToast('发货成功，已通知买家')
    refreshCurrent()
    loadToShipCount()
  } catch (e) {
    showToast(e.message || '发货失败')
  } finally {
    shipSubmitting.value = false
  }
}

/** 打开物流进度：节点由后端按订单实时返回，前端不再自己拼状态 */
function openTracks(order) {
  trackingOrder.value = order
  tracksShow.value = true
}

async function onReceipt(order) {
  try {
    await showConfirmDialog({ title: '确认收货', message: '确认已经收到货并验过吗？确认后钱会结算给卖家。' })
  } catch (e) {
    return
  }
  acting.value = order.orderNo
  try {
    await confirmSecondhandOrder(order.orderNo)
    showSuccessToast('交易完成')
    refreshCurrent()
  } catch (e) {
    showToast(e.message || '确认收货失败')
  } finally {
    acting.value = ''
  }
}

async function onToggleItem(item, status) {
  if (Number(status) === 1) {
    // 后端只支持下架；重新上架等同重新发布，避免这里假装成功
    showToast('暂不支持重新上架，请重新发布该闲置')
    return
  }
  acting.value = item.itemId
  try {
    await updateSecondhandItem(item.itemId, { status })
    showSuccessToast('已下架')
    refreshCurrent()
  } catch (e) {
    showToast(e.message || '操作失败')
  } finally {
    acting.value = ''
  }
}

</script>

<style scoped>
.order-card__reject {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #d4380d;
}

.section {
  padding-top: 10px;
}

.items-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.order-card {
  padding: 12px 14px;
}

.order-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.order-card__no {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.order-card__title {
  margin-top: 8px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
}

.order-card__meta {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--mida-text-weak);
}

.order-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--mida-border);
}

.order-card__amount {
  color: #e8590c;
  font-size: 15px;
}

.order-card__actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

/* 卡片里补商品缩略图：只有单号/标题时，买家和卖家都分不清是哪件闲置 */
.order-card__goods {
  display: flex;
  gap: 10px;
  margin-top: 8px;
}

.order-card__goods-text {
  flex: 1;
  min-width: 0;
}

.order-card__goods-text .order-card__title {
  margin-top: 0;
}

.order-card__ship {
  margin: 8px 0 0;
  padding: 5px 8px;
  border-radius: 6px;
  background: #f7f8fa;
  font-size: 11px;
  color: #4e5969;
  word-break: break-all;
}

.sell-head {
  margin-bottom: 8px;
  font-size: 12px;
}

.order-filters {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
  overflow-x: auto;
}

.order-filters__item {
  flex: 0 0 auto;
  padding: 5px 12px;
  border: 1px solid var(--mida-border, #e5e6eb);
  border-radius: 14px;
  background: #fff;
  color: #4e5969;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.order-filters__item--active {
  border-color: #ff6b2c;
  background: #fff3ea;
  color: #ff6b2c;
}

.ship-form {
  padding: 18px 16px 24px;
}

.ship-form__head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 12px;
}

.ship-form__head h3 {
  margin: 0;
  font-size: 16px;
}

.ship-form__types {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ship-form__tip {
  margin: 8px 0 12px;
  font-size: 12px;
}

.ship-form__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 6px 16px 10px;
}

.ship-form__chip {
  padding: 4px 10px;
  border: 1px solid #e5e6eb;
  border-radius: 12px;
  background: #fff;
  color: #4e5969;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.ship-form__chip--active {
  border-color: #ff6b2c;
  background: #fff3ea;
  color: #ff6b2c;
}

.ship-form__submit {
  margin-top: 18px;
}

.ship-form__note {
  margin: 8px 0 0;
  font-size: 11px;
  text-align: center;
}
</style>
