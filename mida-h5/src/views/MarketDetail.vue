<template>
  <div class="page market-detail">
    <van-nav-bar title="闲置详情" left-arrow fixed placeholder @click-left="router.back()" />

    <StateView :loading="loading" :error="error" :empty="false" @retry="load">
      <template v-if="item">
        <div v-if="Number(item.auditStatus) !== 1" class="section">
          <div class="card detail-audit">
            <div class="detail-audit__head">
              <van-tag :type="Number(item.auditStatus) === 2 ? 'danger' : 'warning'" plain>
                {{ Number(item.auditStatus) === 2 ? '已驳回' : '审批中' }}
              </van-tag>
              <span class="muted">
                {{ Number(item.auditStatus) === 2 ? '按驳回原因修改后可重新提交' : '管理员通过后才对外展示' }}
              </span>
            </div>
            <p v-if="Number(item.auditStatus) === 2 && item.rejectReason" class="detail-audit__reason">
              驳回原因：{{ item.rejectReason }}
            </p>
            <van-button
              v-if="isMine"
              size="small"
              type="primary"
              round
              plain
              @click="router.push(`/market/publish?edit=${item.itemId}`)"
            >
              {{ Number(item.auditStatus) === 2 ? '修改并重新提交' : '修改内容' }}
            </van-button>
          </div>
        </div>

        <div class="section">
          <div class="detail-cover-wrap">
            <van-image v-if="item.imageUrl" :src="item.imageUrl" fit="cover" class="detail-cover-image" />
            <div
              v-else
              class="detail-cover"
              :style="{ background: theme.background, color: theme.color }"
            >
              <van-icon :name="theme.icon" class="detail-cover__icon" />
            </div>
            <span class="detail-cover__condition">{{ item.condition }}</span>
            <span class="detail-cover__views">{{ item.viewCount || 0 }} 人看过</span>
          </div>
        </div>

        <div class="section">
          <div class="card">
            <div class="detail-price">
              <strong>¥{{ item.price }}</strong>
              <span v-if="Number(item.originalPrice)">原价 ¥{{ item.originalPrice }}</span>
            </div>
            <div class="detail-title">{{ item.title }}</div>
            <div class="detail-tags">
              <van-tag type="primary" plain>{{ item.category }}</van-tag>
              <van-tag plain>{{ item.condition }}</van-tag>
              <van-tag v-if="item.cityCode" plain>{{ cityText(item.cityCode) }}</van-tag>
            </div>
            <p class="detail-desc">{{ item.description || '卖家没有写更多说明，可以聊一聊问清楚。' }}</p>
          </div>
        </div>

        <div class="section">
          <div class="card seller-card">
            <div class="seller-card__main" @click="openSeller">
              <UserAvatar
                :src="seller?.avatarUrl || ''"
                :name="seller?.nickname || item.sellerName || '卖'"
                :size="44"
              />
              <div class="seller-card__info">
                <div class="seller-card__name">
                  {{ seller?.nickname || item.sellerName }}
                  <van-tag size="mini" plain type="primary">发布者</van-tag>
                </div>
                <div class="muted seller-card__hint">
                  这件闲置由 {{ seller?.nickname || item.sellerName }} 发布，点「聊一聊」直接联系 TA
                </div>
                <div class="seller-card__meta">
                  <van-tag type="primary" plain>{{ sellerLevel }}</van-tag>
                  <span v-if="seller?.creditScore" class="muted">信用 {{ seller.creditScore }}</span>
                </div>
                <div class="muted">{{ seller?.schoolName || '西昌学院' }}</div>
              </div>
            </div>
            <van-button size="small" plain type="primary" round @click="openSeller">看主页</van-button>
          </div>
        </div>

        <div class="section">
          <div class="card detail-rules">
            <div class="card__title">交易说明</div>
            <ul class="muted">
              <template v-if="HYBRID_MODE">
                <li>真实后端是“下单锁货 → 线下确认交易”，没有钱包付款和发货流程。</li>
                <li>拍下后商品会被锁定，和卖家当面验货、确认无误后再完成交易。</li>
              </template>
              <template v-else>
                <li>拍下后从钱包余额付款，卖家发货前可以联系对方确认细节。</li>
                <li>收到货确认无误后再点「确认收货」，钱才会结算给卖家。</li>
              </template>
              <li>建议同校当面验货；脱离平台私下转账不受保护。</li>
            </ul>
          </div>
        </div>
      </template>
    </StateView>

    <div v-if="item" class="bottom-bar detail-actions">
      <div class="detail-actions__price">
        <span class="muted">到手价</span>
        <strong>¥{{ item.price }}</strong>
      </div>
      <template v-if="isMine">
        <van-button round plain type="primary" @click="goMine">管理我的闲置</van-button>
        <van-button round plain icon="upgrade" @click="goBoost">曝光</van-button>
      </template>
      <template v-else>
        <van-button round plain icon="chat-o" :loading="chatLoading" @click="onChat">
          {{ chatLoading ? '正在打开…' : `与${seller?.nickname || item.sellerName || '卖家'}聊一聊` }}
        </van-button>
        <van-button
          round
          type="primary"
          :disabled="Number(item.status) !== 1 || Number(item.auditStatus) !== 1"
          :loading="buying"
          @click="onBuy"
        >
          {{ Number(item.auditStatus) !== 1 ? '待审核' : Number(item.status) === 1 ? '立即购买' : itemStatusText }}
        </van-button>
      </template>
    </div>

    <PayPasswordDialog
      v-model:show="payDialogShow"
      title="闲置支付密码"
      :amount="item?.price"
      tip="付款后资金由平台托管，确认收货后结算给卖家；订单 3 分钟内未支付会自动关闭。"
      @confirm="onPayConfirm"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import StateView from '@/components/StateView.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import PayPasswordDialog from '@/components/PayPasswordDialog.vue'
import {
  createSecondhandOrder,
  getSecondhandItem,
  paySecondhandOrder
} from '@/api/secondhand'
import { createSession } from '@/api/im'
import { HYBRID_MODE } from '@/api/hybrid'
import { getWallet } from '@/api/trade'
import { useUserStore } from '@/stores/user'
import { AUTH_LEVEL, label as enumLabel } from '@/constants/enums'
import { SECONDHAND_ITEM_STATUS, categoryTheme } from '@/constants/secondhand'
import { ALL_CITIES } from '@/constants/regions'
import { toastPayFailure } from '@/utils/payError'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const item = ref(null)
const seller = ref(null)
const wallet = ref(null)
const loading = ref(false)
const error = ref(null)
const buying = ref(false)
const chatLoading = ref(false)
const payDialogShow = ref(false)
const pendingOrderNo = ref('')

const theme = computed(() => categoryTheme(item.value?.category))
const isMine = computed(() => String(item.value?.sellerId) === String(userStore.userId))
const sellerLevel = computed(() => enumLabel(AUTH_LEVEL, seller.value?.authLevel || 1))
const itemStatusText = computed(() => enumLabel(SECONDHAND_ITEM_STATUS, item.value?.status, '已下架'))

function cityText(code) {
  if (!code) return '同城'
  const city = ALL_CITIES.find((item) => item.code === String(code))
  return city ? city.name : '其他城市'
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const result = await getSecondhandItem(route.params.id)
    item.value = result.item
    seller.value = result.seller
    getWallet().then((data) => { wallet.value = data }).catch(() => {})
  } catch (e) {
    error.value = e
  } finally {
    loading.value = false
  }
}

function openSeller() {
  if (seller.value?.userId) {
    router.push(`/user/${seller.value.userId}`)
  } else {
    showToast('卖家信息加载中，稍后再试')
  }
}

function goBoost() {
  router.push({
    path: '/value-added',
    query: { type: 2, targetType: 'goods', targetId: item.value?.itemId || '' }
  })
}

async function onChat() {
  if (!seller.value) {
    showToast('卖家信息加载中，稍后再试')
    return
  }
  if (!(await userStore.ensureLevel(2))) {
    showToast('聊天需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: route.fullPath } })
    return
  }
  if (chatLoading.value) return
  chatLoading.value = true
  try {
    // POST /api/v1/sessions 会复用两人已有的单聊，所以「已加搭子」时进的是同一条会话，不会再显示陌生人；
    // 还没加搭子时新建的会话由后端标记 stranger，聊天页据此提示"陌生人会话"。
    const result = await createSession({ targetId: String(seller.value.userId) })
    const sessionId = result?.sessionId || result?.id
    if (!sessionId) throw new Error('empty session')
    router.push({
      path: `/chat/${sessionId}`,
      query: {
        from: 'market',
        itemId: item.value.itemId,
        itemTitle: item.value.title,
        peerName: seller.value.nickname || ''
      }
    })
  } catch (e) {
    showToast(e.message || '打开聊天失败')
  } finally {
    chatLoading.value = false
  }
}

async function onBuy() {
  if (Number(item.value?.auditStatus) !== 1) {
    showToast('该闲置还在审核中，暂时不能下单')
    return
  }
  if (Number(item.value?.status) !== 1) {
    showToast(itemStatusText.value)
    return
  }
  if (!(await userStore.ensureLevel(2))) {
    showToast('购买闲置需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: route.fullPath } })
    return
  }
  if (wallet.value && Number(wallet.value.available) < Number(item.value.price)) {
    showToast('钱包余额不足，先想办法收款再来拍')
    return
  }

  try {
    await showConfirmDialog({
      title: '确认购买',
      message: `${item.value.title}\n从钱包余额支付 ¥${item.value.price}，付款后等待卖家发货`,
      confirmButtonText: '下一步'
    })
  } catch (e) {
    return
  }

  buying.value = true
  try {
    // 第一步：锁货建单（3 分钟内有效），第二步才输入支付密码
    const created = await createSecondhandOrder({ itemId: item.value.itemId })
    pendingOrderNo.value = created.orderNo
    payDialogShow.value = true
  } catch (e) {
    showToast(e.message || '下单失败')
  } finally {
    buying.value = false
  }
}

async function onPayConfirm(payPassword) {
  if (!pendingOrderNo.value) return
  buying.value = true
  try {
    await paySecondhandOrder(pendingOrderNo.value, payPassword)
    payDialogShow.value = false
    showSuccessToast('支付成功，等待卖家发货')
    router.push('/market/orders?tab=buy')
  } catch (e) {
    toastPayFailure(e, e.message || '支付失败')
  } finally {
    buying.value = false
  }
}

function goMine() {
  router.push('/market/orders?tab=items')
}

onMounted(load)
</script>

<style scoped>
.detail-audit {
  border: 1px solid #ffd8bf;
  background: #fff7f0;
}

.detail-audit__head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.detail-audit__reason {
  margin: 8px 0;
  color: #d4380d;
  line-height: 1.6;
}

.card__title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}

.detail-cover-wrap {
  position: relative;
  height: 220px;
  border-radius: 14px;
  overflow: hidden;
}

.detail-cover,
.detail-cover-image {
  width: 100%;
  height: 100%;
}

.detail-cover {
  display: flex;
  align-items: center;
  justify-content: center;
}

.detail-cover__icon {
  font-size: 82px;
  opacity: 0.82;
}

.detail-cover__condition,
.detail-cover__views {
  position: absolute;
  padding: 3px 9px;
  border-radius: 10px;
  font-size: 11px;
  color: #fff;
  background: rgba(0, 0, 0, 0.3);
}

.detail-cover__condition {
  left: 10px;
  top: 10px;
}

.detail-cover__views {
  right: 10px;
  bottom: 10px;
}

.detail-price {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.detail-price strong {
  color: #e8590c;
  font-size: 26px;
}

.detail-price span {
  color: var(--mida-text-weak);
  font-size: 12px;
  text-decoration: line-through;
}

.detail-title {
  margin-top: 8px;
  font-size: 17px;
  font-weight: 600;
  line-height: 1.45;
}

.detail-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}

.detail-desc {
  margin: 12px 0 0;
  color: #4e5969;
  font-size: 13px;
  line-height: 1.8;
  white-space: pre-wrap;
}

.seller-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.seller-card__main {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  cursor: pointer;
}

.seller-card__avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #ff7a45;
  background: #ffe7d9;
  font-size: 16px;
  font-weight: 600;
}

.seller-card__info {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.seller-card__name {
  font-size: 15px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 6px;
}

.seller-card__hint {
  font-size: 12px;
  line-height: 1.5;
}

.seller-card__meta {
  display: flex;
  align-items: center;
  gap: 6px;
}

.detail-rules ul {
  margin: 0;
  padding-left: 18px;
  line-height: 1.8;
}

.detail-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.detail-actions__price {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.detail-actions__price strong {
  color: #e8590c;
  font-size: 20px;
}

.detail-actions :deep(.van-button) {
  padding-left: 14px;
  padding-right: 14px;
}

/* 桌面端：左图右信息，信息区自上而下排列 */
@media (min-width: 1024px) {
  .market-detail {
    display: flex;
    flex-direction: column;
    min-height: 100vh;
  }

  .market-detail :deep(.state-view) {
    flex: 1;
    display: grid;
    grid-template-columns: minmax(0, 1fr) 420px;
    grid-template-areas:
      'cover info'
      'cover seller'
      'cover rules';
    gap: 16px 20px;
    padding: 22px 28px 40px;
    align-items: start;
  }

  .market-detail :deep(.state-view) > .section {
    padding: 0;
  }

  .market-detail :deep(.state-view) > .section:nth-child(1) {
    grid-area: cover;
    align-self: stretch;
  }

  .market-detail :deep(.state-view) > .section:nth-child(2) {
    grid-area: info;
  }

  .market-detail :deep(.state-view) > .section:nth-child(3) {
    grid-area: seller;
  }

  .market-detail :deep(.state-view) > .section:nth-child(4) {
    grid-area: rules;
  }

  .detail-cover-wrap {
    height: 100%;
    min-height: 440px;
    border-radius: 18px;
  }

  .detail-cover__icon {
    font-size: 120px;
  }

  .detail-title {
    font-size: 20px;
  }

  .detail-price strong {
    font-size: 30px;
  }

  .detail-actions {
    margin-top: auto;
    padding: 14px 28px calc(14px + env(safe-area-inset-bottom));
  }
}
</style>
