<template>
  <div class="page split-page">
    <van-nav-bar title="费用分摊" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="section">
      <div class="split-intro">
        <div class="split-intro__icon">
          <van-icon name="balance-pay" />
        </div>
        <div>
          <h1>成团后，费用算清楚</h1>
          <p>分摊单由需求成团时后端自动创建。发起人填总额，其余成员确认后，后端会拆成 N 笔转账。</p>
        </div>
      </div>
    </div>

    <div class="section">
      <div class="card split-lookup">
        <div class="split-block__title">查分摊单</div>
        <van-field
          v-model="lookupId"
          type="digit"
          placeholder="填分摊单 ID"
          clearable
          @keyup.enter="lookup"
        />
        <van-button block round type="primary" :loading="loading" @click="lookup">查询</van-button>
        <p class="muted split-lookup__tip">
          后端没有“按需求查分摊单”的接口，只有按分摊单 ID 查询。ID 一般由发起人从成团结果里拿到。
        </p>
      </div>
    </div>

    <StateView v-if="split || loading || error" :loading="loading" :error="error" :empty="false" @retry="load">
      <template v-if="split">
      <div class="section">
        <div class="split-hero" :style="{ borderColor: statusColor }">
          <div class="split-hero__head">
            <div>
              <span class="split-hero__eyebrow">分摊单</span>
              <strong>{{ split.splitNo }}</strong>
            </div>
            <van-tag :color="statusColor" plain>{{ statusLabel }}</van-tag>
          </div>
          <div class="split-hero__amounts">
            <div>
              <span>总额</span>
              <strong>{{ split.totalAmount ? `¥${money(split.totalAmount)}` : '待填' }}</strong>
            </div>
            <div>
              <span>人均</span>
              <strong>{{ split.perAmount ? `¥${money(split.perAmount)}` : '—' }}</strong>
            </div>
            <div>
              <span>人数</span>
              <strong>{{ split.memberCount || memberList.length }}</strong>
            </div>
          </div>
          <div class="split-hero__progress">
            <span :style="{ width: `${progress}%` }" />
          </div>
          <p class="split-hero__note">
            已确认 {{ confirmedCount }} / {{ payerCount }} 人，发起人不参与分摊。
          </p>
        </div>
      </div>

      <div class="section">
        <div class="card">
          <div class="split-block__head">
            <div class="split-block__title">参与人</div>
            <span class="muted">{{ split.memberIds?.length || 0 }} 人</span>
          </div>
          <div class="split-members">
            <div v-for="member in memberList" :key="member.userId" class="split-member">
              <UserAvatar :src="member.avatarUrl || ''" :name="member.nickname || `用户 ${member.userId}`" :size="36" />
              <div class="split-member__main">
                <strong>{{ member.nickname || `用户 ${member.userId}` }}</strong>
                <span v-if="member.isInitiator">发起人 · 不参与分摊</span>
                <span v-else>{{ member.confirmed ? '已确认' : '待确认' }}</span>
              </div>
              <van-tag v-if="member.isInitiator" plain type="primary">发起人</van-tag>
              <van-tag v-else :type="member.confirmed ? 'success' : 'warning'" plain>
                {{ member.confirmed ? '已确认' : '待确认' }}
              </van-tag>
            </div>
          </div>
          <van-button
            v-if="split.demandId"
            block
            size="small"
            plain
            type="primary"
            class="split-members__demand"
            @click="router.push(`/demand/${split.demandId}`)"
          >
            查看关联需求
          </van-button>
        </div>
      </div>

      <div v-if="canFillTotal" class="section">
        <div class="card split-action">
          <div class="split-block__title">填总额</div>
          <p class="muted split-action__desc">
            总额按“人数 - 1”均摊，你自己不付。填完以后成员会看到自己的人均金额。
          </p>
          <van-field
            v-model="totalInput"
            type="number"
            placeholder="比如 120.00"
            clearable
          >
            <template #left-icon><span class="split-action__yuan">¥</span></template>
          </van-field>
          <van-button block round type="primary" :loading="filling" @click="saveTotal">
            保存总额
          </van-button>
        </div>
      </div>

      <div v-if="canConfirm" class="section">
        <div class="card split-action">
          <div class="split-block__title">你的分摊</div>
          <div class="split-action__amount">¥{{ money(split.perAmount) }}</div>
          <p class="muted split-action__desc">
            点确认即用支付密码把「你这一份」转给发起人；其他人都确认后整单才算结清。
          </p>
          <div class="split-action__buttons">
            <van-button block round plain type="danger" :loading="confirming" @click="onConfirm(false)">
              拒绝
            </van-button>
            <van-button block round type="primary" :loading="confirming" @click="onConfirm(true)">
              确认分摊
            </van-button>
          </div>
        </div>
      </div>

      <div class="section">
        <div class="card split-status-note">
          <van-icon :name="statusIcon" :color="statusColor" />
          <div>
            <strong>{{ statusLabel }}</strong>
            <span>{{ statusHint }}</span>
          </div>
        </div>
      </div>
      </template>
    </StateView>

    <PayPasswordDialog
      ref="payDialog"
      v-model:show="payShow"
      title="确认分摊"
      :amount="split?.perAmount || ''"
      tip="确认后将立即从余额扣除你这一份并转给发起人。"
      @confirm="onPayConfirm"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import PayPasswordDialog from '@/components/PayPasswordDialog.vue'
import StateView from '@/components/StateView.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { confirmSplit, fillSplitTotal, getSplitDetail } from '@/api/split'
import { getUserHomepage } from '@/api/social'
import { splitStatusColor, splitStatusText } from '@/constants/social'
import { useUserStore } from '@/stores/user'
import { toastPayFailure } from '@/utils/payError'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const lookupId = ref(String(route.params.id || ''))
const split = ref(null)
const loading = ref(false)
const error = ref(null)
const filling = ref(false)
const confirming = ref(false)
const payShow = ref(false)
const payDialog = ref(null)
const totalInput = ref('')
const memberProfiles = ref({})

const statusLabel = computed(() => splitStatusText(split.value?.status))
const statusColor = computed(() => splitStatusColor(split.value?.status))
const memberList = computed(() => {
  const ids = Array.isArray(split.value?.memberIds) ? split.value.memberIds : []
  const confirmed = new Set((split.value?.confirmedUserIds || []).map((id) => String(id)))
  return ids.map((id) => {
    const userId = String(id)
    const profile = memberProfiles.value[userId] || {}
    return {
      userId,
      nickname: profile.nickname || '',
      avatarUrl: profile.avatarUrl || '',
      isInitiator: userId === String(split.value?.initiatorId || ''),
      confirmed: confirmed.has(userId)
    }
  })
})
const payerCount = computed(() => Math.max(1, Number(split.value?.memberCount || memberList.value.length || 1) - 1))
const confirmedCount = computed(() => {
  const initiator = String(split.value?.initiatorId || '')
  return (split.value?.confirmedUserIds || [])
    .map((id) => String(id))
    .filter((id) => id !== initiator)
    .length
})
const progress = computed(() => Math.min(100, Math.round((confirmedCount.value / payerCount.value) * 100)))
const isInitiator = computed(() => String(split.value?.initiatorId || '') === String(userStore.userId || ''))
const isMember = computed(() => memberList.value.some((item) => item.userId === String(userStore.userId || '')))
const canFillTotal = computed(() => isInitiator.value && Number(split.value?.status) === 0)
const canConfirm = computed(() =>
  isMember.value
  && !isInitiator.value
  && [1, 2].includes(Number(split.value?.status))
  && !memberList.value.find((item) => item.userId === String(userStore.userId || ''))?.confirmed
)

const statusHint = computed(() => {
  const status = Number(split.value?.status)
  if (status === 0) return '等发起人填总额，填完后成员才能确认。'
  if (status === 1) return '总额已填好，等每位成员确认；有人拒绝会整单退回重算。'
  if (status === 2) return '已经有人确认，还差几位；全部确认后自动拆转账。'
  if (status === 3) return '全员确认完成，后端已经生成转账。'
  if (status === 4) return '有人拒绝，整单已取消，需要重新发起。'
  return ''
})
const statusIcon = computed(() => {
  const status = Number(split.value?.status)
  if (status === 3) return 'checked'
  if (status === 4) return 'close'
  if (status === 0) return 'edit'
  return 'clock-o'
})

function money(value) {
  return Number(value || 0).toFixed(2)
}

async function load() {
  const splitId = String(route.params.id || '').trim()
  if (!splitId) {
    split.value = null
    return
  }
  loading.value = true
  error.value = null
  try {
    split.value = await getSplitDetail(splitId)
    lookupId.value = splitId
    totalInput.value = split.value?.totalAmount ? money(split.value.totalAmount) : ''
    await loadMemberProfiles()
  } catch (e) {
    error.value = e
    split.value = null
  } finally {
    loading.value = false
  }
}

async function loadMemberProfiles() {
  const ids = (split.value?.memberIds || []).map(String)
  const results = await Promise.allSettled(ids.map((id) => getUserHomepage(id)))
  const profiles = {}
  results.forEach((result, index) => {
    if (result.status === 'fulfilled' && result.value) {
      profiles[ids[index]] = {
        nickname: result.value.nickname,
        avatarUrl: result.value.avatarUrl
      }
    }
  })
  memberProfiles.value = profiles
}

async function saveTotal() {
  const amount = Number(totalInput.value)
  if (!Number.isFinite(amount) || amount <= 0) {
    showToast('填一个大于 0 的总额')
    return
  }
  try {
    await showConfirmDialog({
      title: '确认总额',
      message: `总额 ¥${amount.toFixed(2)}，按 ${payerCount.value} 人均摊，每人约 ¥${(amount / payerCount.value).toFixed(2)}`,
      confirmButtonText: '保存'
    })
  } catch (e) {
    return
  }
  filling.value = true
  try {
    await fillSplitTotal(split.value.splitId, amount)
    showToast('总额已保存')
    await load()
  } catch (e) {
    showToast(e.message || '保存失败')
  } finally {
    filling.value = false
  }
}

async function onConfirm(confirm) {
  if (!confirm) {
    try {
      await showConfirmDialog({
        title: '拒绝分摊',
        message: '你拒绝后整单会取消，所有确认记录清空，确定吗？',
        confirmButtonText: '拒绝'
      })
    } catch (e) {
      return
    }
    await submitConfirm(false)
    return
  }
  // 确认要真的扣钱，先弹支付密码；拿到密码再提交
  payShow.value = true
}

async function onPayConfirm(payPassword) {
  await submitConfirm(true, payPassword)
}

async function submitConfirm(confirm, payPassword) {
  confirming.value = true
  payDialog.value?.setSubmitting?.(true)
  try {
    const result = await confirmSplit(split.value.splitId, confirm, payPassword)
    const status = Number(result?.splitStatus ?? result)
    showToast(status === 3 ? '全员确认完成，分摊已结清' : status === 4 ? '已拒绝，分摊单取消' : '已确认，等其他人确认')
    payShow.value = false
    await load()
  } catch (e) {
    // 密码错了留在弹窗里让用户重输，不用重新点一遍。
    // 注意不能调 payDialog.reset()：它会清掉全局 pay-error 事件刚写进去的具体原因
    // （"支付密码错误，还可以重试 N 次"），用户就只剩一个空弹窗，误以为支付失败没原因。
    toastPayFailure(e, e.message || '操作失败')
  } finally {
    confirming.value = false
    payDialog.value?.setSubmitting?.(false)
  }
}

function lookup() {
  const id = String(lookupId.value || '').trim()
  if (!id) {
    showToast('先填分摊单 ID')
    return
  }
  if (String(route.params.id || '') === id) {
    load()
  } else {
    router.push(`/split/${id}`)
  }
}

onMounted(load)
</script>

<style scoped>
.split-page {
  padding-bottom: 24px;
}

.split-intro {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 16px;
  border-radius: 16px;
  background: linear-gradient(120deg, #fff8f1 0%, #ffe9d9 100%);
  border: 1px solid rgba(255, 122, 69, 0.12);
}

.split-intro__icon {
  flex: none;
  width: 44px;
  height: 44px;
  border-radius: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  color: var(--mida-primary);
  font-size: 23px;
}

.split-intro h1 {
  margin: 0;
  font-size: 18px;
  color: #8f431b;
}

.split-intro p {
  margin: 5px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #ad6339;
}

.split-block__title {
  font-size: 15px;
  font-weight: 600;
}

.split-block__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 8px;
}

.split-lookup :deep(.van-cell) {
  margin: 10px 0;
  padding: 9px 12px;
  border-radius: 10px;
  background: #f5f6f8;
}

.split-lookup__tip {
  margin: 8px 0 0;
  line-height: 1.55;
}

.split-hero {
  padding: 16px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid;
  box-shadow: 0 6px 20px rgba(31, 35, 41, 0.05);
}

.split-hero__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.split-hero__head > div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.split-hero__eyebrow {
  font-size: 10px;
  letter-spacing: 1.6px;
  color: var(--mida-text-weak);
}

.split-hero__head strong {
  font-size: 14px;
  word-break: break-all;
}

.split-hero__amounts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid #f1f2f4;
}

.split-hero__amounts > div {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.split-hero__amounts span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.split-hero__amounts strong {
  font-size: 18px;
  font-variant-numeric: tabular-nums;
}

.split-hero__progress {
  height: 5px;
  margin-top: 14px;
  border-radius: 999px;
  background: #f2f3f5;
  overflow: hidden;
}

.split-hero__progress span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ff9a6c, #f4511e);
  transition: width 0.3s ease;
}

.split-hero__note {
  margin: 7px 0 0;
  font-size: 11.5px;
  color: var(--mida-text-weak);
}

.split-members {
  display: flex;
  flex-direction: column;
}

.split-member {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 0;
  border-bottom: 1px solid #f4f5f6;
}

.split-member:last-child {
  border-bottom: none;
}

.split-member__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.split-member__main strong {
  font-size: 13px;
}

.split-member__main span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.split-members__demand {
  margin-top: 10px;
}

.split-action__desc {
  margin: 6px 0 10px;
  line-height: 1.6;
}

.split-action :deep(.van-cell) {
  margin-bottom: 10px;
  padding: 9px 12px;
  border-radius: 10px;
  background: #f5f6f8;
}

.split-action__yuan {
  color: var(--mida-primary-deep);
  font-weight: 700;
}

.split-action__amount {
  margin: 8px 0 0;
  color: #d4581a;
  font-size: 30px;
  font-weight: 700;
  line-height: 1.1;
}

.split-action__buttons {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.4fr);
  gap: 8px;
}

.split-status-note {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.split-status-note > .van-icon {
  flex: none;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff4e8;
  font-size: 19px;
}

.split-status-note strong {
  display: block;
  font-size: 13px;
}

.split-status-note span {
  display: block;
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--mida-text-weak);
}
</style>
