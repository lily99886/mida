<template>
  <div class="page demand-detail">
    <van-nav-bar title="需求详情" left-arrow fixed placeholder @click-left="router.back()">
      <template v-if="!auditing && !closed && !rejected" #right>
        <van-icon name="share-o" size="20" @click="onShare" />
      </template>
    </van-nav-bar>

    <!-- 审核状态条：审核中/被驳回时只有发起者能看到这条需求，必须让他知道为什么、下一步做什么 -->
    <div v-if="demand && isOwner && (auditing || rejected)" class="audit-banner" :class="{ 'audit-banner--reject': rejected }">
      <van-icon :name="auditing ? 'clock-o' : 'warning-o'" class="audit-banner__icon" />
      <div class="audit-banner__text">
        <template v-if="auditing">
          <strong>审核中，等待管理员审核</strong>
          <p>通过后需求才会出现在广场并对外展示；审核期间只有你自己能看到。</p>
        </template>
        <template v-else>
          <strong>审核未通过</strong>
          <p>驳回原因：{{ demand.rejectReason || '未填写原因' }}</p>
          <p class="muted">按原因修改后会重新提交审核，通过后自动进入广场。</p>
        </template>
      </div>
      <van-button v-if="rejected" size="mini" type="primary" round plain @click="goEdit">修改重提</van-button>
    </div>

    <div class="section">
      <StateView :loading="loading" :error="error" :empty="!loading && !error && !demand" empty-text="需求不存在或已下架" @retry="load">
        <div v-if="demand" class="card">
          <div class="detail__head">
            <div class="detail__title">{{ demand.title }}</div>
            <van-tag :color="statusColor" plain>{{ statusText }}</van-tag>
          </div>
          <div class="detail__grid">
            <div class="detail__row"><span class="muted">活动类型</span><span>{{ demand.activityType }}</span></div>
            <div class="detail__row"><span class="muted">开始时间</span><span>{{ formatTime(demand.startTime) }}</span></div>
            <div v-if="demand.endTime" class="detail__row"><span class="muted">结束时间</span><span>{{ formatTime(demand.endTime) }}</span></div>
            <div class="detail__row"><span class="muted">地点</span><span>{{ demand.locationName }}</span></div>
            <div class="detail__row"><span class="muted">人数</span><span>{{ demand.joinedCount ?? 1 }} / {{ demand.needCount }}</span></div>
            <div class="detail__row"><span class="muted">性别限制</span><span>{{ genderText }}</span></div>
            <div class="detail__row"><span class="muted">报名门槛</span><span>{{ levelNeeded }}</span></div>
            <div class="detail__row"><span class="muted">费用方式</span><span>{{ feeText }}</span></div>
            <div class="detail__row"><span class="muted">参与方式</span><span>{{ joinModeText }}</span></div>
          </div>
          <div v-if="demand.description" class="detail__desc">{{ demand.description }}</div>
          <div v-if="!auditing && !closed" class="detail__tools">
            <span class="detail__tool" @click="onShare">
              <van-icon name="share-o" /> 分享给搭子
            </span>
            <span class="detail__tool detail__tool--danger" @click="reportShow = true">
              <van-icon name="warning-o" /> 举报需求
            </span>
          </div>
        </div>
      </StateView>
    </div>

    <div v-if="demand" class="section">
      <div class="card detail__publisher">
        <div class="muted detail__publisher-label">发起者</div>
        <div v-if="publisherLoading" class="muted">加载中…</div>
        <div v-else-if="publisher" class="detail__publisher-main" @click="openPublisher">
          <div class="detail__publisher-avatar">{{ (publisher.nickname || '觅').slice(0, 1) }}</div>
          <div class="detail__publisher-info">
            <div class="detail__publisher-name">
              {{ publisher.nickname || demand.publisherId }}
              <van-tag size="mini" plain type="primary">L{{ publisher.authLevel }}</van-tag>
              <van-tag v-if="isOwner" size="mini" plain type="warning">我自己</van-tag>
            </div>
            <div class="muted">
              {{ publisher.schoolName || '学校未公开' }} · {{ publisher.distance || '距离未知' }}
            </div>
          </div>
          <van-icon name="arrow" class="detail__publisher-arrow" />
        </div>
        <div v-else class="muted detail__publisher-empty">{{ publisherError }}</div>
      </div>
    </div>

    <div v-if="demand" class="section">
      <div class="card detail__progress">
        <div class="detail__section-title">拼单进度</div>
        <van-progress
          :percentage="progressPercent"
          :show-pivot="false"
          stroke-width="8"
          :color="progressPercent >= 100 ? '#00b42a' : '#ff7a45'"
        />
        <div class="detail__progress-rows">
          <span class="muted">已拼 {{ progress.joined || demand.joinedCount || 0 }} / {{ progress.need || demand.needCount }} 人</span>
          <span v-if="progress.lack" class="muted">还差 {{ progress.lack }} 人成团</span>
          <span v-else class="detail__progress-done">人数已满</span>
        </div>
        <p v-if="expiryHint" class="detail__progress-hint">{{ expiryHint }}</p>
        <p v-if="isDirectJoin" class="detail__progress-hint">
          先到先得：参与即占一个名额，满员自动成团；取消参与会释放名额。
        </p>
      </div>
    </div>

    <div v-if="demand && isDirectJoin && participants.length" class="section">
      <div class="card">
        <div class="detail__section-title">已参与 {{ participants.length }} 人</div>
        <div class="detail__members">
          <div v-for="p in participants" :key="p.userId" class="detail__member">
            <UserAvatar :src="p.avatarUrl || ''" :name="p.nickname || '觅'" :size="38" />
            <span class="detail__member-name">{{ p.nickname || `用户 ${p.userId}` }}</span>
            <van-tag v-if="String(p.userId) === String(userStore.userId)" size="mini" plain type="primary">我</van-tag>
          </div>
        </div>
      </div>
    </div>

    <div v-if="demand && isOwner" class="section">
      <div class="card">
        <div class="detail__section-title">{{ isDirectJoin ? '参与者（发起者可见）' : '报名审核（发起者可见）' }}</div>
        <CursorList
          ref="signupListRef"
          :fetcher="fetchSignups"
          row-key="signupId"
          :empty-text="isDirectJoin ? '还没有人参与' : '还没有人报名'"
          class="detail__signups"
        >
          <template #item="{ item }">
            <div class="signup-item">
              <div class="signup-item__main">
                <div class="signup-item__name">
                  {{ item.nickname || item.userId }}
                  <van-tag size="mini" plain type="primary">L{{ item.authLevel }}</van-tag>
                  <van-tag size="mini" plain>信用 {{ item.creditScore ?? '—' }}</van-tag>
                </div>
                <div v-if="item.message" class="muted">{{ item.message }}</div>
              </div>
              <div class="signup-item__actions">
                <template v-if="Number(item.auditStatus) === 0">
                  <van-button size="mini" type="primary" @click="onAudit(item, 1)">通过</van-button>
                  <van-button size="mini" plain @click="onAudit(item, 2)">拒绝</van-button>
                </template>
                <van-tag v-else plain>{{ signupText(item.auditStatus) }}</van-tag>
              </div>
            </div>
          </template>
        </CursorList>
        <div v-if="canForm" class="detail__form">
          <van-button size="small" type="primary" plain @click="onForm">手动成团</van-button>
        </div>
      </div>
    </div>

    <div v-if="demand" class="bottom-bar">
      <div class="detail__action">
        <div class="detail__quota muted">
          <span>剩余名额 {{ remainSeats }}</span>
          <span v-if="isDirectJoin && !isOwner && joinHint" class="detail__quota-hint"> · {{ joinHint }}</span>
        </div>
        <van-button
          v-if="!isOwner && isDirectJoin"
          type="primary"
          round
          :plain="myJoined"
          :disabled="joinDisabled"
          :loading="actionLoading"
          @click="onJoinAction"
        >
          {{ joinActionText }}
        </van-button>
        <van-button
          v-else-if="!isOwner"
          type="primary"
          round
          :disabled="actionDisabled"
          :loading="actionLoading"
          @click="onPrimaryAction"
        >
          {{ primaryActionText }}
        </van-button>
        <template v-else>
          <van-button v-if="auditing" type="primary" round plain disabled>等待管理员审核</van-button>
          <van-button v-else-if="rejected" type="primary" round plain @click="goEdit">修改后重新提交</van-button>
          <van-button v-else-if="closed" type="primary" round plain disabled>需求已关闭</van-button>
          <van-button v-else type="primary" round plain @click="goChat">进入群聊</van-button>
          <van-button
            v-if="canEdit"
            size="small"
            round
            plain
            icon="edit"
            @click="goEdit"
          >
            修改
          </van-button>
          <van-button
            v-if="canEdit"
            size="small"
            round
            plain
            type="danger"
            icon="delete-o"
            :loading="deleting"
            @click="onDelete"
          >
            删除
          </van-button>
          <van-button
            v-if="Number(demand?.status) === 2"
            size="small"
            round
            plain
            icon="upgrade"
            @click="goBoost"
          >
            置顶
          </van-button>
        </template>
      </div>
    </div>

    <van-popup v-model:show="signupPopup" position="bottom" round>
      <div class="detail__popup">
        <div class="detail__popup-title">报名留言</div>
        <van-field
          v-model="signupMessage"
          type="textarea"
          rows="3"
          maxlength="200"
          show-word-limit
          placeholder="简单介绍自己，便于发起者审核"
        />
        <van-button type="primary" block round :loading="actionLoading" @click="onSignup">
          提交报名
        </van-button>
      </div>
    </van-popup>

    <ShareToFriendPopup
      v-model:show="shareShow"
      :title="demand?.title || '搭子需求'"
      :subtitle="shareSubtitle"
      :route="`/demand/${demandId}`"
    />

    <ReportPopup v-model:show="reportShow" :target-type="2" :target-id="String(demandId)" />
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showDialog, showSuccessToast, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import StateView from '@/components/StateView.vue'
import ReportPopup from '@/components/ReportPopup.vue'
import ShareToFriendPopup from '@/components/ShareToFriendPopup.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { auditSignup, deleteDemand, formDemand, getDemand, getDemandProgress, getJoinEligibility, joinDemand, listParticipants, listSignups, quitDemand, signupDemand } from '@/api/demand'
import { getUserCard } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import {
  AUTH_LEVEL,
  DEMAND_STATUS,
  DEMAND_STATUS_COLOR,
  FEE_MODE,
  GENDER_LIMIT,
  SIGNUP_STATUS,
  label as enumLabel
} from '@/constants/enums'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const demandId = route.params.id
const demand = ref(null)
const signupStatus = ref(null)
const loading = ref(false)
const error = ref(null)
const actionLoading = ref(false)
const signupPopup = ref(false)
const signupMessage = ref('')
const signupListRef = ref(null)
const reportShow = ref(false)
const shareShow = ref(false)
const publisher = ref(null)
const publisherLoading = ref(false)
const publisherError = ref('')
const progress = ref({ joined: 0, need: 0, lack: 0, percent: 0 })
const deleting = ref(false)
const eligibility = ref(null)
const participants = ref([])

const isOwner = computed(() => String(demand.value?.publisherId || '') === String(userStore.userId || ''))
// 1=报名审核(默认) 2=直接参与拼单；老数据没有 joinMode 时按报名审核处理
const isDirectJoin = computed(() => Number(demand.value?.joinMode) === 2)
const joinModeText = computed(() =>
  isDirectJoin.value ? '直接参与 · 先到先得' : '报名审核 · 发起者通过后占位'
)
const myJoined = computed(
  () => Number(eligibility.value?.myStatus ?? signupStatus.value) === 1
)
const joinDisabled = computed(() => {
  if (actionLoading.value) return true
  // 已参与的按钮是"取消参与"，任何状态下都该可点
  if (myJoined.value) return false
  return !eligibility.value?.canJoin
})
const joinHint = computed(() => {
  if (myJoined.value) return '你已在拼单里'
  return eligibility.value?.reason || ''
})
const joinActionText = computed(() => {
  if (myJoined.value) return '取消参与'
  if (eligibility.value?.canJoin) return '立即参与拼单'
  const reason = eligibility.value?.reason || ''
  // 按钮上只放短文案，完整原因在上面那行提示里
  if (reason.includes('成团')) return '已成团'
  if (reason.includes('已满') || reason.includes('名额已满')) return '名额已满'
  if (reason.includes('截止')) return '拼单已截止'
  if (reason.includes('结束')) return '拼单已结束'
  if (reason.includes('审核')) return '审核中'
  return reason ? '暂不可参与' : '立即参与拼单'
})

// 只有审核中(1)/已驳回(7)/招募中(2)能改；成团后改条件会影响已报名的人
const canEdit = computed(
  () => isOwner.value && [1, 2, 7].includes(Number(demand.value?.status))
)
const progressPercent = computed(() => Number(progress.value.percent || 0))
const expiryHint = computed(() => {
  if (!demand.value?.startTime || closed.value) return ''
  const start = new Date(String(demand.value.startTime).replace(/-/g, '/')).getTime()
  if (Number.isNaN(start)) return ''
  const hours = Math.floor((start - Date.now()) / 3600000)
  if (hours < 0) return '已过开始时间，系统会自动关闭仍未成团的需求'
  if (hours <= 6) return `距离开始不足 ${Math.max(hours, 1)} 小时，人数不够会提醒发起者`
  return ''
})

function openPublisher() {
  if (demand.value?.publisherId) {
    router.push(`/user/${demand.value.publisherId}`)
  }
}

function goBoost() {
  router.push({
    path: '/value-added',
    query: { type: 1, targetType: 'demand', targetId: demand.value?.demandId || '' }
  })
}
const statusText = computed(() => enumLabel(DEMAND_STATUS, Number(demand.value?.status), '—'))
const statusColor = computed(() => DEMAND_STATUS_COLOR[Number(demand.value?.status)] || '#86909c')
const genderText = computed(() => enumLabel(GENDER_LIMIT, Number(demand.value?.genderLimit), '不限'))
const feeText = computed(() => enumLabel(FEE_MODE, Number(demand.value?.feeMode), '免费'))
const shareSubtitle = computed(() => {
  const parts = []
  if (demand.value?.startTime) parts.push(formatTime(demand.value.startTime))
  if (demand.value?.locationName) parts.push(demand.value.locationName)
  return parts.join(' · ')
})
const levelNeeded = computed(() => enumLabel(AUTH_LEVEL, Number(demand.value?.authLimit), 'L1'))
const remainSeats = computed(() => {
  const need = Number(demand.value?.needCount || 0)
  const joined = Number(demand.value?.joinedCount || 0)
  return Math.max(need - joined, 0)
})
const canForm = computed(() => Number(demand.value?.status) === 2 && remainSeats.value > 0)
const auditing = computed(() => Number(demand.value?.status) === 1)
const rejected = computed(() => Number(demand.value?.status) === 7)
const closed = computed(() => Number(demand.value?.status) === 6)
const recruitClosed = computed(() => [3, 4, 5, 6, 7].includes(Number(demand.value?.status)))
const actionDisabled = computed(
  () => auditing.value || rejected.value || recruitClosed.value || Number(signupStatus.value) === 0
)
const primaryActionText = computed(() => {
  if (auditing.value) return '审核中'
  if (recruitClosed.value) return '报名已截止'
  // 这里是"我的报名"在等发起者审核，不是需求本身在审核，文案要区分开
  if (Number(signupStatus.value) === 0) return '报名审核中'
  if (Number(signupStatus.value) === 1) return '退出需求'
  return '报名参加'
})

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '—'
}

function signupText(status) {
  return enumLabel(SIGNUP_STATUS, Number(status), '—')
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const data = await getDemand(demandId)
    demand.value = data?.demand || null
    // 报名状态由详情接口一并返回，不再拉报名列表反查（非参与者拉列表会 1004 弹「无权访问该资源」）
    signupStatus.value = data?.signupStatus ?? null
    await Promise.all([loadPublisher(), loadProgress(), loadJoinState()])
    // 审核中每隔一段时间自动拉一次：管理员在后台通过后，用户端不刷新也能看到状态变化
    if (auditing.value) {
      startAuditPolling()
    } else {
      stopAuditPolling()
    }
  } catch (e) {
    error.value = e
  } finally {
    loading.value = false
  }
}

let pollTimer = null

function stopAuditPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

/** 审核中自动跟进：状态从 1 变成 2/7 时立刻提示，并把详情、进度一起刷新 */
function startAuditPolling() {
  stopAuditPolling()
  pollTimer = setInterval(async () => {
    if (document.hidden) return
    try {
      const data = await getDemand(demandId)
      const next = data?.demand
      if (!next) return
      const before = Number(demand.value?.status)
      const after = Number(next.status)
      demand.value = next
      signupStatus.value = data?.signupStatus ?? null
      if (before !== after) {
        stopAuditPolling()
        if (after === 2) showSuccessToast('审核已通过，需求已在广场展示')
        if (after === 7) showToast('需求被驳回，请按原因修改后重新提交')
        await Promise.all([loadPublisher(), loadProgress(), loadJoinState()])
      }
    } catch (e) {
      // 轮询失败静默处理，不打断用户阅读
    }
  }, 15000)
}

function onVisible() {
  if (!document.hidden && auditing.value) load()
}

onMounted(() => {
  if (typeof document !== 'undefined') {
    document.addEventListener('visibilitychange', onVisible)
  }
})

onUnmounted(() => {
  stopAuditPolling()
  if (typeof document !== 'undefined') {
    document.removeEventListener('visibilitychange', onVisible)
  }
})

async function loadProgress() {
  try {
    const data = await getDemandProgress(demandId)
    progress.value = {
      joined: Number(data?.joinedCount ?? 0),
      need: Number(data?.needCount ?? 0),
      lack: Number(data?.lack ?? 0),
      percent: Number(data?.percent ?? 0)
    }
  } catch (e) {
    // 进度是增强信息，取不到就退回详情里的 joinedCount/needCount
    progress.value = { joined: 0, need: 0, lack: 0, percent: 0 }
  }
}

async function loadPublisher() {
  publisher.value = null
  publisherError.value = ''
  if (!demand.value?.publisherId) return
  if (isOwner.value) {
    publisher.value = {
      nickname: userStore.nickname,
      authLevel: userStore.authLevel,
      schoolName: '本人发起',
      distance: '—'
    }
    return
  }
  if (userStore.authLevel < 2) {
    publisherError.value = '发起者名片需要 L2 实名认证后查看'
    return
  }
  publisherLoading.value = true
  try {
    publisher.value = await getUserCard(demand.value.publisherId)
  } catch (e) {
    publisherError.value = e.code === 1004 ? '发起者名片需要 L2 实名认证后查看' : e.message
  } finally {
    publisherLoading.value = false
  }
}

function onShare() {
  shareShow.value = true
}

function fetchSignups({ cursor, size }) {
  return listSignups(demandId, { cursor, size })
}

/**
 * 直接参与模式才需要资格预检与参与者名单：
 * 预检只对"非发起者"发起，发起者自己看名单即可。
 */
async function loadJoinState() {
  if (!demand.value || !isDirectJoin.value) {
    eligibility.value = null
    participants.value = []
    return
  }
  try {
    participants.value = await listParticipants(demandId)
  } catch (e) {
    participants.value = []
  }
  if (isOwner.value) {
    eligibility.value = null
    return
  }
  try {
    eligibility.value = await getJoinEligibility(demandId)
  } catch (e) {
    // 预检失败不影响浏览，按钮退回"暂不可参与"，真正点击时后端还会再校验一次
    eligibility.value = null
  }
}

async function onJoinAction() {
  if (myJoined.value) {
    await onCancelJoin()
    return
  }
  if (!eligibility.value?.canJoin) {
    showToast(eligibility.value?.reason || '当前不可参与')
    return
  }
  actionLoading.value = true
  try {
    const updated = await joinDemand(demandId)
    const formed = Number(updated?.status) === 3
    showSuccessToast(formed ? '参与成功，拼单已成团！' : '已参与拼单，等其他人一起拼')
    await load()
  } catch (e) {
    // 2001 是重复提交（幂等键命中），结果其实已经成功了，不打扰用户
    if (e.code !== 2001) showToast(e.message)
    await loadJoinState()
  } finally {
    actionLoading.value = false
  }
}

async function onCancelJoin() {
  try {
    await showDialog({
      title: '取消参与',
      message: '取消后名额会释放给其他人；如果这单已经成团，会退回招募中继续拼。确认取消？',
      showCancelButton: true
    })
  } catch (e) {
    return
  }
  actionLoading.value = true
  try {
    await quitDemand(demandId)
    showSuccessToast('已取消参与，名额已释放')
    await load()
  } catch (e) {
    showToast(e.message)
  } finally {
    actionLoading.value = false
  }
}

function onPrimaryAction() {
  if (Number(signupStatus.value) === 1) {
    onQuit()
    return
  }
  signupPopup.value = true
}

async function onSignup() {
  actionLoading.value = true
  try {
    await signupDemand(demandId, { message: signupMessage.value.trim() || undefined })
    signupPopup.value = false
    showSuccessToast('报名已提交，等待发起者审核')
    await load()
    signupListRef.value?.refresh()
  } catch (e) {
    if (e.code !== 2001) showToast(e.message)
  } finally {
    actionLoading.value = false
  }
}

function goEdit() {
  router.push({ path: '/publish', query: { id: String(demandId) } })
}

async function onDelete() {
  try {
    await showDialog({
      title: '删除需求',
      message: '删除后这条需求在广场和其他人那里都会消失，已报名的搭子会收到通知，确认删除？',
      showCancelButton: true
    })
  } catch (e) {
    return
  }
  deleting.value = true
  try {
    await deleteDemand(demandId)
    showSuccessToast('需求已删除')
    router.replace('/plaza')
  } catch (e) {
    showToast(e.message)
  } finally {
    deleting.value = false
  }
}

async function onQuit() {
  await showDialog({ title: '退出需求', message: '退出后名额会释放给候补，确认退出？', showCancelButton: true })
  actionLoading.value = true
  try {
    await quitDemand(demandId)
    showSuccessToast('已退出')
    await load()
  } catch (e) {
    showToast(e.message)
  } finally {
    actionLoading.value = false
  }
}

async function onAudit(item, action) {
  try {
    const data = await auditSignup(demandId, item.signupId, action)
    showSuccessToast(data?.formed ? '已通过，人数已满自动成团' : '已处理')
    await load()
    signupListRef.value?.refresh()
  } catch (e) {
    showToast(e.message)
  }
}

async function onForm() {
  await showDialog({ title: '手动成团', message: '未满员成团后不能再接受报名，确认？', showCancelButton: true })
  try {
    await formDemand(demandId)
    showSuccessToast('已成团')
    await load()
  } catch (e) {
    showToast(e.message)
  }
}

function goChat() {
  const sessionId = demand.value?.sessionId
  if (!sessionId) {
    showToast('成团后才有群聊')
    return
  }
  router.push(`/chat/${sessionId}`)
}

onMounted(async () => {
  await load()
  if (isOwner.value) {
    await nextTick()
    signupListRef.value?.refresh()
  }
})
</script>

<style scoped>
/* 审核状态条：贴在导航下面，发起者一眼能看到"审核中/被驳回"以及原因 */
.audit-banner {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 10px 16px 0;
  padding: 12px 14px;
  border: 1px solid #ffd8bf;
  border-radius: 12px;
  background: #fff8f2;
}

.audit-banner--reject {
  border-color: #ffccc7;
  background: #fff2f0;
}

.audit-banner__icon {
  margin-top: 2px;
  font-size: 18px;
  color: #ff7d00;
}

.audit-banner--reject .audit-banner__icon {
  color: #f53f3f;
}

.audit-banner__text {
  flex: 1;
  min-width: 0;
}

.audit-banner__text strong {
  display: block;
  font-size: 13px;
  color: #873800;
}

.audit-banner--reject .audit-banner__text strong {
  color: #a8071a;
}

.audit-banner__text p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #4e5969;
  word-break: break-word;
}

.detail__head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.detail__title {
  flex: 1;
  font-size: 17px;
  font-weight: 600;
  line-height: 1.4;
}

.detail__grid {
  margin-top: 12px;
  border-top: 1px dashed #e5e6eb;
  padding-top: 8px;
}

.detail__row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 5px 0;
  font-size: 13px;
}

.detail__desc {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #e5e6eb;
  font-size: 13px;
  line-height: 1.7;
  white-space: pre-wrap;
  color: #4e5969;
}

.detail__tools {
  display: flex;
  justify-content: flex-end;
  gap: 16px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed #e5e6eb;
  font-size: 12px;
  color: var(--mida-primary);
}

.detail__tool {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.detail__tool--danger {
  color: var(--mida-danger);
}

.detail__publisher-label {
  margin-bottom: 8px;
}

.detail__publisher-main {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.detail__publisher-arrow {
  margin-left: auto;
  color: #c2c7ce;
  font-size: 15px;
}

.detail__publisher-avatar {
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

.detail__publisher-info {
  flex: 1;
  min-width: 0;
}

.detail__publisher-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 4px;
}

.detail__publisher-empty {
  line-height: 1.6;
}

.detail__section-title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 10px;
}

.signup-item {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 0;
  border-bottom: 1px solid #f2f3f5;
}

.signup-item__name {
  font-size: 14px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.signup-item__actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.detail__form {
  padding-top: 12px;
  text-align: right;
}

.detail__action {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.detail__quota {
  font-size: 12px;
}

.detail__quota-hint {
  color: #ff7a45;
}

.detail__members {
  display: flex;
  flex-wrap: wrap;
  gap: 14px 18px;
  margin-top: 12px;
}

.detail__member {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  width: 72px;
}

.detail__member-name {
  font-size: 12px;
  color: #4e5969;
  max-width: 72px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.detail__popup {
  padding: 16px;
}

.detail__popup-title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 10px;
}

.detail__popup .van-button {
  margin-top: 14px;
}
</style>
