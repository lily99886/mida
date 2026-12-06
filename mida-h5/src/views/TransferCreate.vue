<template>
  <div class="page transfer">
    <van-nav-bar title="发起转账" left-arrow fixed placeholder @click-left="router.back()" />

    <template v-if="!result">
      <div v-if="payReady === false" class="section">
        <div class="card transfer__gate">
          <div class="transfer__gate-title">
            <van-icon name="warning-o" /> 还没有设置支付密码
          </div>
          <p class="muted">
            转账必须用 6 位数字支付密码确认。请先设置密码，设置完回到本页即可继续转账。
          </p>
          <van-button type="primary" block round @click="goSetPayPassword">去设置支付密码</van-button>
        </div>
      </div>

      <div class="section">
        <div class="card">
          <van-cell title="收款搭子" :value="payeeLabel" is-link @click="openFriendSheet" />
          <van-field
            v-if="!selectedFriend"
            v-model="form.payeeId"
            label="用户 ID"
            maxlength="20"
            placeholder="也可以直接填对方用户 ID"
          />
          <p v-else class="muted transfer__payee-tip">
            已互相关注，可直接转账；金额、附言照常填写。
          </p>
          <van-field
            v-model="form.amount"
            label="金额"
            type="number"
            placeholder="0.00，最多两位小数"
          >
            <template #button><span class="muted">元</span></template>
          </van-field>
          <van-field v-model="form.remark" label="附言" maxlength="100" placeholder="付款说明，会过敏感词初审" />
          <van-field v-model="form.scene" label="场景" readonly is-link @click="sceneSheet = true">
            <template #input>
              <span>{{ sceneText }}</span>
            </template>
          </van-field>
          <div class="transfer__quick">
            <span
              v-for="preset in quickAmounts"
              :key="preset"
              :class="['transfer__quick-item', { 'transfer__quick-item--on': Number(form.amount) === preset }]"
              @click="form.amount = String(preset)"
            >
              ¥{{ preset }}
            </span>
          </div>
        </div>
      </div>

      <div class="section">
        <div class="card transfer__wallet">
          <div class="transfer__wallet-row">
            <span class="muted">可用余额</span>
            <span class="amount">¥{{ formatAmount(wallet?.available) }}</span>
          </div>
          <div class="transfer__wallet-row">
            <span class="muted">当日剩余额度</span>
            <span class="amount">¥{{ formatAmount(wallet?.remainQuota) }}</span>
          </div>
          <div class="transfer__wallet-row">
            <span class="muted">冻结金额</span>
            <span class="amount">¥{{ formatAmount(wallet?.frozen) }}</span>
          </div>
        </div>
      </div>

      <div class="bottom-bar">
        <van-button
          type="primary"
          block
          round
          :loading="submitting"
          :disabled="payReady === false"
          @click="onSubmit"
        >
          确认转账
        </van-button>
        <p class="muted transfer__tip">{{ riskHint }}</p>
      </div>
    </template>

    <template v-else>
      <div class="section">
        <div class="card transfer__result">
          <van-icon :name="resultIcon" :color="resultColor" size="42" />
          <div class="transfer__result-title">{{ resultTitle }}</div>
          <div class="transfer__result-amount amount">¥{{ formatAmount(form.amount) }}</div>
          <div class="muted">单号 {{ result.transferNo }}</div>

          <div v-if="result.delayUntil && Number(result.status) === 1" class="transfer__delay">
            延迟到账中，剩余 {{ remainingText }}
            <div class="muted">到期时间 {{ formatTime(result.delayUntil) }}</div>
          </div>

          <div v-if="Number(result.status) === 4" class="transfer__risk">
            该笔转账已被风控拦截，资金不会入账，如有疑问请提交举报或联系客服。
          </div>

          <div class="transfer__result-actions">
            <van-button
              v-if="canCancel"
              type="primary"
              block
              round
              plain
              :loading="cancelling"
              @click="onCancel"
            >
              延迟期内撤销
            </van-button>
            <van-button v-if="chatSessionId" block round type="primary" @click="backToChat">
              返回聊天
            </van-button>
            <van-button block round :plain="Boolean(chatSessionId)" @click="router.replace('/transfers')">
              查看转账记录
            </van-button>
            <van-button block round plain @click="resetForm">再转一笔</van-button>
          </div>
        </div>
      </div>
    </template>

    <PayPasswordDialog
      v-model:show="payDialogShow"
      title="转账支付密码"
      :amount="form.amount"
      tip="转账需要支付密码确认，输入后立即从钱包余额扣款。"
      @confirm="onPayConfirm"
    />

    <van-action-sheet
      v-model:show="sceneSheet"
      :actions="sceneActions"
      cancel-text="取消"
      close-on-click-action
      @select="onSceneSelect"
    />

    <van-popup v-model:show="friendSheet" position="bottom" round>
      <div class="transfer__friend-sheet">
        <div class="transfer__friend-title">选择收款搭子</div>
        <van-search
          v-model="friendKeyword"
          shape="round"
          placeholder="搜索昵称或用户 ID"
          background="transparent"
        />
        <p v-if="friendsLoading" class="muted transfer__friend-empty">加载搭子列表…</p>
        <div v-else-if="filteredFriends.length" class="transfer__friend-list">
          <div
            v-for="friend in filteredFriends"
            :key="friend.userId"
            class="transfer__friend-row"
            @click="selectFriend(friend)"
          >
            <div class="transfer__friend-avatar">{{ friend.nickname.slice(0, 1) }}</div>
            <div class="transfer__friend-main">
              <div class="transfer__friend-name">{{ friend.nickname }}</div>
              <div class="muted">已互相关注 · {{ friend.userId }}</div>
            </div>
            <van-icon name="arrow" class="muted" />
          </div>
        </div>
        <van-empty v-else description="还没有搭子，先去「搭子」页加一个" />
        <van-button block plain round class="transfer__manual" @click="useManualPayee">
          手动输入用户 ID
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import { cancelTransfer, createTransfer, getWallet } from '@/api/trade'
import { listFriends } from '@/api/friend'
import { getPayPasswordState } from '@/api/auth'
import PayPasswordDialog from '@/components/PayPasswordDialog.vue'
import { filterFriends, normalizeMatch } from '@/utils/friendList'
import { TRANSFER_SCENE, TRANSFER_STATUS, label as enumLabel } from '@/constants/enums'
import { useUserStore } from '@/stores/user'
import { toastPayFailure } from '@/utils/payError'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const payeeFromQuery = route.query.payeeId
const selectedFriend = ref(
  payeeFromQuery && route.query.payeeName
    ? { userId: String(payeeFromQuery), nickname: String(route.query.payeeName), sessionId: '' }
    : null
)
const form = reactive({
  payeeId: payeeFromQuery ? String(payeeFromQuery) : '',
  amount: '',
  remark: '',
  scene: Number(route.query.scene || 1)
})

const wallet = ref(null)
const submitting = ref(false)
const cancelling = ref(false)
const result = ref(null)
const remainingText = ref('')
const sceneSheet = ref(false)
const friendSheet = ref(false)
const friendKeyword = ref('')
const friends = ref([])
const friendsLoading = ref(false)

/**
 * 转账卡片落到哪个会话：优先用后端回传的 sessionId。
 * 从好友列表直接转账时请求里没有会话上下文，后端会自动建两人单聊并把 ID 返回，
 * 用上它结果页才能一键回到对话看到自己刚发出的转账气泡（与微信一致）。
 */
const chatSessionId = computed(() => {
  const fromResult = result.value?.sessionId
  if (fromResult) return String(fromResult)
  return route.query.sessionId ? String(route.query.sessionId) : ''
})

function backToChat() {
  if (!chatSessionId.value) return
  router.replace(`/chat/${chatSessionId.value}`)
}
const friendsLoaded = ref(false)
const quickAmounts = [10, 20, 50, 100, 200]
const payDialogShow = ref(false)
// null=还在查；false=没设置，先阻断；true=可以用密码转账
const payReady = ref(null)
let timer = null

const payeeLabel = computed(() => {
  if (selectedFriend.value) return `${selectedFriend.value.nickname}（${selectedFriend.value.userId}）`
  return form.payeeId ? `用户 ${form.payeeId}` : '选择搭子或填写 ID'
})
const filteredFriends = computed(() => filterFriends(friends.value, friendKeyword.value))

const sceneActions = Object.entries(TRANSFER_SCENE).map(([value, name]) => ({
  name,
  value: Number(value)
}))
const sceneText = computed(() => enumLabel(TRANSFER_SCENE, Number(form.scene), '直接转账'))
const riskHint = computed(() => {
  const amount = Number(form.amount)
  if (amount >= 200) {
    return '该金额可能触发中风险：延迟到账，延迟期内可撤销；单笔上限以钱包额度为准。'
  }
  return '提交后按风控分级处理：低风险即时到账，中风险延迟到账且延迟期内可撤销。'
})
const canCancel = computed(() => Number(result.value?.status) === 1 && Boolean(result.value?.delayUntil))
const resultTitle = computed(() => enumLabel(TRANSFER_STATUS, Number(result.value?.status), '已提交'))
const resultColor = computed(() => {
  const status = Number(result.value?.status)
  if (status === 2) return '#00b42a'
  if (status === 4) return '#f53f3f'
  if (status === 3) return '#86909c'
  return '#ff7d00'
})
const resultIcon = computed(() => {
  const status = Number(result.value?.status)
  if (status === 2) return 'passed'
  if (status === 4) return 'warning-o'
  return 'clock-o'
})

function formatAmount(value) {
  return Number(value ?? 0).toFixed(2)
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : ''
}

function tickCountdown() {
  clearInterval(timer)
  const target = result.value?.delayUntil ? new Date(String(result.value.delayUntil).replace(' ', 'T')).getTime() : 0
  if (!target) {
    remainingText.value = ''
    return
  }
  const update = () => {
    const diff = target - Date.now()
    if (diff <= 0) {
      remainingText.value = '即将入账'
      clearInterval(timer)
      return
    }
    const minutes = Math.floor(diff / 60000)
    const seconds = Math.floor((diff % 60000) / 1000)
    remainingText.value = `${minutes} 分 ${String(seconds).padStart(2, '0')} 秒`
  }
  update()
  timer = setInterval(update, 1000)
}

async function loadFriends(force = false) {
  if (friendsLoading.value || (friendsLoaded.value && !force)) return
  friendsLoading.value = true
  try {
    const page = await listFriends({ size: 50 })
    friends.value = (page?.list || []).map(normalizeMatch)
    const matched = friends.value.find((item) => item.userId === String(form.payeeId))
    if (matched) selectedFriend.value = matched
  } catch (e) {
    friends.value = []
  } finally {
    friendsLoading.value = false
    friendsLoaded.value = true
  }
}

function openFriendSheet() {
  friendSheet.value = true
  friendKeyword.value = ''
  loadFriends()
}

function selectFriend(friend) {
  selectedFriend.value = friend
  form.payeeId = String(friend.userId)
  friendSheet.value = false
}

function useManualPayee() {
  selectedFriend.value = null
  form.payeeId = ''
  friendSheet.value = false
}

function validate() {
  if (!form.payeeId || String(form.payeeId) === String(userStore.userId)) return '收款方不能为空且不能是自己'
  const amount = Number(form.amount)
  if (!form.amount || Number.isNaN(amount) || amount <= 0) return '请输入正确金额'
  if (!/^\d+(\.\d{1,2})?$/.test(String(form.amount))) return '金额最多两位小数'
  return ''
}

async function onSubmit() {
  const message = validate()
  if (message) {
    showToast(message)
    return
  }
  try {
    await showConfirmDialog({
      title: '确认转账',
      message: `收款方 ${selectedFriend.value ? `${selectedFriend.value.nickname}（${selectedFriend.value.userId}）` : form.payeeId}\n金额 ¥${Number(form.amount).toFixed(2)} · ${sceneText.value}\n${form.remark ? `附言：${form.remark}` : '无附言'}`,
      confirmButtonText: '下一步'
    })
  } catch (e) {
    return
  }
  // 第二步：支付密码。没设置过密码的人先引导去设置，不能直接进支付弹窗
  if (payReady.value !== true) {
    await checkPayPassword()
  }
  if (payReady.value === false) {
    try {
      await showConfirmDialog({
        title: '还没有支付密码',
        message: '转账需要用 6 位数字支付密码确认，先去设置支付密码吗？',
        confirmButtonText: '去设置'
      })
      goSetPayPassword()
    } catch (e) {
      // 用户取消
    }
    return
  }
  payDialogShow.value = true
}

async function checkPayPassword() {
  try {
    const state = await getPayPasswordState()
    // 只有明确返回 set=false 才拦人；字段缺失（接口降级/老版本）时放行，由后端 5002 兜底，
    // 避免"明明设过密码却被挡在设置页"。
    payReady.value = typeof state?.set === 'boolean' ? state.set : true
  } catch (e) {
    // 查不到状态就放行，后端仍会用 5002 兜底
    payReady.value = true
  }
}

function goSetPayPassword() {
  router.push({ path: '/security', query: { focus: 'pay' } })
}

async function onPayConfirm(payPassword) {
  submitting.value = true
  try {
    const data = await createTransfer({
      payeeId: String(form.payeeId),
      sessionId: route.query.sessionId ? String(route.query.sessionId) : undefined,
      amount: Number(Number(form.amount).toFixed(2)),
      scene: Number(form.scene),
      payPassword,
      remark: form.remark.trim() || undefined
    })
    payDialogShow.value = false
    result.value = data
    showSuccessToast('转账成功')
    tickCountdown()
  } catch (e) {
    // 5003 支付密码错误时保留弹窗，让用户直接重输
    toastPayFailure(e)
  } finally {
    submitting.value = false
  }
}

function onSceneSelect(action) {
  form.scene = Number(action.value)
}

async function onCancel() {
  cancelling.value = true
  try {
    await cancelTransfer(result.value.transferNo)
    result.value = { ...result.value, status: 3, delayUntil: null }
    remainingText.value = ''
    clearInterval(timer)
    showSuccessToast('已撤销，资金原路退回')
  } catch (e) {
    showToast(e.message)
  } finally {
    cancelling.value = false
  }
}

function resetForm() {
  result.value = null
  form.amount = ''
  form.remark = ''
  clearInterval(timer)
}

onMounted(async () => {
  await userStore.fetchProfile().catch(() => {})
  checkPayPassword()
  loadFriends()
  try {
    wallet.value = await getWallet()
  } catch (e) {
    wallet.value = null
  }
})

onBeforeUnmount(() => clearInterval(timer))
</script>

<style scoped>
.transfer__gate {
  border: 1px solid #ffe0b2;
  background: #fff9f0;
}

.transfer__gate-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
  color: #b25e00;
}

.transfer__gate p {
  margin: 8px 0 12px;
  line-height: 1.6;
}

.transfer__payee-tip {
  margin: 0;
  padding: 0 16px 8px;
  line-height: 1.6;
}

.transfer__friend-sheet {
  padding: 16px;
  max-height: 70vh;
  overflow-y: auto;
}

.transfer__friend-title {
  font-size: 16px;
  font-weight: 600;
  text-align: center;
  margin-bottom: 8px;
}

.transfer__friend-list {
  max-height: 46vh;
  overflow-y: auto;
}

.transfer__friend-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 4px;
  border-bottom: 1px solid #f2f3f5;
}

.transfer__friend-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: #ffe7d9;
  color: #ff7a45;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.transfer__friend-main {
  flex: 1;
  min-width: 0;
}

.transfer__friend-name {
  font-size: 15px;
  font-weight: 600;
}

.transfer__friend-empty {
  padding: 16px;
  text-align: center;
}

.transfer__manual {
  margin-top: 14px;
}

.transfer__wallet-row {
  display: flex;
  justify-content: space-between;
  padding: 5px 0;
  font-size: 13px;
}

.transfer__tip {
  margin: 8px 0 0;
  line-height: 1.6;
}

.transfer__quick {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 16px 14px;
}

.transfer__quick-item {
  padding: 4px 12px;
  border-radius: 14px;
  background: #f2f3f5;
  font-size: 12px;
  color: var(--mida-text);
}

.transfer__quick-item--on {
  background: #ffe7d9;
  color: var(--mida-primary);
  font-weight: 600;
}

.transfer__result {
  text-align: center;
}

.transfer__result-title {
  font-size: 16px;
  font-weight: 600;
  margin-top: 8px;
}

.transfer__result-amount {
  font-size: 26px;
  font-weight: 700;
  margin: 6px 0 4px;
}

.transfer__delay {
  margin-top: 12px;
  padding: 10px;
  border-radius: 8px;
  background: #fff7e8;
  color: #ff7d00;
  font-size: 13px;
  line-height: 1.7;
}

.transfer__risk {
  margin-top: 12px;
  padding: 10px;
  border-radius: 8px;
  background: #ffece8;
  color: #f53f3f;
  font-size: 13px;
  line-height: 1.7;
}

.transfer__result-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 18px;
}
</style>
