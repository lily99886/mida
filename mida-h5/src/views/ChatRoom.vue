<template>
  <div class="page chat">
    <van-nav-bar :title="title" left-arrow fixed placeholder @click-left="router.back()">
      <template #right>
        <van-icon name="ellipsis" size="20" @click="menuShow = true" />
      </template>
    </van-nav-bar>

    <div v-if="marketContext" class="chat__context" @click="goMarketItem">
      <van-icon name="shop-o" />
      <span class="chat__context-text">正在咨询闲置：{{ marketContext.itemTitle || marketContext.itemId }}</span>
      <van-icon name="arrow" />
    </div>

    <!-- 陌生人会话：没加搭子时只允许从闲置/需求发起沟通，这里明示身份并给出加搭子入口 -->
    <div v-if="stranger && !isGroupChat" class="chat__stranger">
      <van-icon name="warning-o" class="chat__stranger-icon" />
      <div class="chat__stranger-text">
        <strong>陌生人会话</strong>
        <span>你们还不是搭子，只能就闲置或需求沟通，加为搭子后才能长期聊天。</span>
      </div>
      <van-button size="mini" type="primary" round :loading="addingFriend" @click="onAddFriend">
        加搭子
      </van-button>
    </div>

    <div v-if="!localMode && !mockMode && socketState !== 'online'" class="chat__offline">
      实时连接不可用，已切换为轮询补齐消息
    </div>

    <div ref="bodyRef" class="chat__body">
      <div v-if="hasOlder" class="chat__older">
        <van-button size="mini" plain type="primary" :loading="loadingOlder" @click="loadOlder">
          加载更早消息
        </van-button>
      </div>

      <StateView
        :loading="loading"
        :error="error"
        :empty="!loading && !error && messages.length === 0"
        empty-text="还没有消息，先打个招呼吧"
        @retry="loadLatest"
      >
        <ChatBubble
          v-for="item in messages"
          :key="item.messageId || item.clientMsgId"
          :message="item"
          :self-id="selfId"
          @click="onMessageTap(item)"
          @retry="onRetry"
          @open-link="onOpenLink"
        />
      </StateView>
    </div>

    <div class="chat__input">
      <van-field
        v-model="draft"
        class="chat__field"
        type="textarea"
        rows="1"
        autosize
        maxlength="1000"
        placeholder="说点什么…"
      />
      <van-button size="small" plain icon="add-o" @click="moreShow = true" />
      <van-button
        size="small"
        type="primary"
        :loading="sending"
        :disabled="!draft.trim()"
        @click="sendText"
      >
        发送
      </van-button>
    </div>

    <van-popup v-model:show="moreShow" position="bottom" round>
      <div class="chat__popup">
        <div class="chat__popup-title">更多操作</div>
        <div class="chat__more">
          <van-button block round plain icon="card" @click="openCardPopup">发送卡片</van-button>
          <van-button block round plain icon="balance-pay" @click="openTransferPick">转账给成员</van-button>
        </div>
        <p class="muted chat__popup-tip">
          群聊里不再提供"直接转账给对方"，先选人再转账，避免转错人。
        </p>
      </div>
    </van-popup>

    <van-popup v-model:show="transferPickShow" position="bottom" round>
      <div class="chat__members">
        <div class="chat__members-title">选择转账对象</div>
        <div
          v-for="member in transferCandidates"
          :key="member.userId"
          class="chat__member chat__member--clickable"
          @click="pickPayee(member)"
        >
          <div class="chat__member-avatar">{{ (member.nickname || '觅').slice(0, 1) }}</div>
          <div class="chat__member-name">{{ member.nickname || member.userId }}</div>
          <van-icon name="arrow" />
        </div>
        <p v-if="!transferCandidates.length" class="muted chat__members-tip">群里还没有其他成员</p>
      </div>
    </van-popup>

    <van-popup v-model:show="cardPopup" position="bottom" round>
      <div class="chat__popup">
        <div class="chat__popup-title">发送卡片</div>
        <div class="chat__popup-row">
          <span class="muted">卡片类型</span>
          <van-radio-group v-model="cardForm.cardType" direction="horizontal">
            <van-radio :name="1">需求</van-radio>
            <van-radio :name="2">转账</van-radio>
            <van-radio :name="3">二手</van-radio>
          </van-radio-group>
        </div>
        <van-field v-model="cardForm.bizNo" label="单据编号" maxlength="32" placeholder="只传编号，内容由服务端渲染" />
        <van-button type="primary" block round :loading="sendingCard" @click="sendCard">发送</van-button>
        <p class="muted chat__popup-tip">卡片只携带 bizNo，正文由 GET /cards/{'{type}'}/{'{bizNo}'} 渲染，查不到走空态。</p>
      </div>
    </van-popup>

    <!-- 右上角三个点：QQ 风格会话菜单（置顶/免打扰/屏蔽/文件/清空/删除/举报） -->
    <ChatMenuPanel
      v-model:show="menuShow"
      :title="title"
      :avatar="peerAvatar"
      :is-group="isGroupChat"
      :is-admin="isGroupAdmin"
      :member-count="members.length"
      :pinned="prefs.pinned"
      :muted="prefs.muted"
      :blocked="blocked"
      :is-friend="!stranger"
      @toggle="onTogglePref"
      @block="onToggleBlock"
      @action="onMenuAction"
    />

    <van-popup v-model:show="membersShow" position="bottom" round>
      <div class="chat__members">
        <div class="chat__members-title">群成员（{{ members.length }}）</div>
        <div
          v-for="member in members"
          :key="member.userId"
          class="chat__member chat__member--clickable"
          @click="openMember(member)"
        >
          <div class="chat__member-avatar">{{ (member.nickname || '觅').slice(0, 1) }}</div>
          <div class="chat__member-name">
            {{ member.nickname || member.userId }}
            <van-tag v-if="Number(member.role) === 1" size="mini" plain type="primary">群主</van-tag>
            <van-tag v-if="String(member.userId) === selfId" size="mini" plain>我</van-tag>
          </div>
          <van-button
            v-if="isGroupAdmin && String(member.userId) !== selfId"
            size="mini"
            plain
            type="danger"
            @click.stop="onKick(member)"
          >
            踢出
          </van-button>
          <van-icon v-else name="arrow" />
        </div>

        <div v-if="isGroupChat" class="chat__member-actions">
          <van-button block round plain icon="plus" @click="openInvite">邀请搭子进群</van-button>
          <van-button v-if="isGroupAdmin" block round plain icon="edit" @click="onRename">
            修改群名
          </van-button>
          <van-button v-if="isGroupAdmin" block round plain type="danger" @click="onDissolve">
            解散群聊
          </van-button>
          <van-button v-else block round plain @click="onQuit">退出群聊</van-button>
        </div>
        <p class="muted chat__members-tip">点成员进个人主页；要转账请用输入框右侧加号选人。</p>
      </div>
    </van-popup>

    <van-popup v-model:show="renameShow" position="bottom" round>
      <div class="chat__members">
        <div class="chat__members-title">修改群名</div>
        <van-field
          v-model="renameValue"
          maxlength="20"
          show-word-limit
          placeholder="2-20 个字"
          class="chat__rename-field"
        />
        <div class="chat__member-actions">
          <van-button block round @click="renameShow = false">取消</van-button>
          <van-button block round type="primary" @click="confirmRename">保存</van-button>
        </div>
      </div>
    </van-popup>

    <van-popup v-model:show="inviteShow" position="bottom" round>
      <div class="chat__members">
        <div class="chat__members-title">邀请搭子进群</div>
        <div
          v-for="friend in inviteCandidates"
          :key="friend.userId"
          class="chat__member chat__member--clickable"
          @click="onInvite(friend)"
        >
          <div class="chat__member-avatar">{{ (friend.nickname || '觅').slice(0, 1) }}</div>
          <div class="chat__member-name">{{ friend.nickname || friend.userId }}</div>
          <van-icon name="plus" />
        </div>
        <p v-if="!inviteCandidates.length" class="muted chat__members-tip">
          没有可邀请的搭子。只有互相关注的搭子才能被拉进群，去「我的搭子」加几个吧。
        </p>
      </div>
    </van-popup>

    <ReportPopup v-model:show="reportShow" :target-type="3" :target-id="sessionId" />
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showDialog, showToast, showSuccessToast } from 'vant'
import ChatBubble from '@/components/ChatBubble.vue'
import ChatMenuPanel from '@/components/ChatMenuPanel.vue'
import StateView from '@/components/StateView.vue'
import ReportPopup from '@/components/ReportPopup.vue'
import {
  addBlacklist,
  addGroupMembers,
  dissolveGroup,
  getSession,
  listMessages,
  quitGroup,
  recallMessage,
  removeBlacklist,
  removeGroupMember,
  renameGroup,
  sendMessage
} from '@/api/im'
import { addFriend, deleteFriend, listFriends } from '@/api/friend'
import { getUserCard, getUserHomepage } from '@/api/auth'
import { createChatSocket } from '@/ws/stomp'
import { useUserStore } from '@/stores/user'
import { getAccessToken } from '@/utils/token'
import { HYBRID_MODE } from '@/api/hybrid'
import { clearHistory, getPrefs, isClearedOut, setPrefs } from '@/utils/chatPrefs'
import {
  appendLocalMessage,
  getLocalThread,
  isLocalSessionId,
  listLocalMessages,
  removeLocalThread
} from '@/utils/localChat'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const sessionId = String(route.params.id)
const localMode = isLocalSessionId(sessionId)
const localThread = localMode ? getLocalThread(sessionId) : null
const selfId = computed(() => String(userStore.userId || ''))
const mockMode = String(import.meta.env.VITE_MOCK).toLowerCase() === 'true'
const title = ref(localThread?.title || '会话')
const messages = ref([])
const loading = ref(false)
const loadingOlder = ref(false)
const error = ref(null)
const nextCursor = ref('')
const hasOlder = ref(false)
const draft = ref('')
const sending = ref(false)
const socketState = ref('idle')
const bodyRef = ref(null)
const menuShow = ref(false)
const cardPopup = ref(false)
const sendingCard = ref(false)
const cardForm = reactive({ cardType: 1, bizNo: '' })
const members = ref([])
const membersShow = ref(false)
const inviteShow = ref(false)
const inviteCandidates = ref([])
const renameShow = ref(false)
const renameValue = ref('')
const reportShow = ref(false)
const peerId = ref('')
const peerAvatar = ref('')
const sessionType = ref(Number(localThread?.type) || 1)
// 好友/陌生人只认后端算好的 stranger（= 两人之间没有 mate_match），
// 本地演示线程没有这条关系，按"已加搭子"处理，避免 Mock 模式整页都在提示陌生人。
const stranger = ref(false)
const addingFriend = ref(false)
const marketContext = computed(() => {
  if (route.query.from !== 'market') return null
  return { itemId: String(route.query.itemId || ''), itemTitle: String(route.query.itemTitle || '') }
})
const moreShow = ref(false)
const transferPickShow = ref(false)
const prefs = ref(getPrefs(sessionId))
const blocked = ref(false)

let socket = null
let pollTimer = null
const pollCursor = ref('')

// 群聊要同时照顾真实会话（type=2）和本地搭子会话（thread.type=2）。
// 之前本地会话一律当成群聊，导致单聊点头像右侧的三个点也弹「群成员」。
const isGroupChat = computed(() => Number(sessionType.value) === 2)

// 群主 = 会话成员里 role=1 的那个人，直接读成员快照，不额外发请求
const isGroupAdmin = computed(() => {
  const me = members.value.find((member) => String(member.userId) === selfId.value)
  return Boolean(me) && Number(me.role) === 1
})

const transferCandidates = computed(() =>
  members.value.filter((member) => String(member.userId) !== selfId.value)
)

function normalizeTime(value) {
  return value ? String(value).replace('T', ' ') : ''
}

function sortMessages(list) {
  return list.slice().sort((a, b) => {
    const left = Number(a.seq ?? a.sequence ?? 0)
    const right = Number(b.seq ?? b.sequence ?? 0)
    if (left === right) return 0
    return left - right
  })
}

function mergeRows(rows) {
  if (!rows?.length) return
  const byId = new Map()
  messages.value.forEach((message) => {
    byId.set(String(message.messageId || message.clientMsgId), message)
  })
  rows.forEach((row) => {
    const incoming = {
      ...row,
      status: Number(row.status ?? 1),
      createdAt: normalizeTime(row.createdAt || row.sentAt)
    }
    const key = String(incoming.messageId || incoming.clientMsgId)
    const localMatch = messages.value.find(
      (message) => message.localOnly && message.clientMsgId && message.clientMsgId === incoming.clientMsgId
    )
    if (localMatch) {
      Object.assign(localMatch, incoming, { localOnly: false })
      return
    }
    byId.set(key, incoming)
  })
  messages.value = sortMessages(Array.from(byId.values()))
}

async function loadLatest() {
  loading.value = true
  error.value = null
  try {
    if (localMode) {
      messages.value = listLocalMessages(sessionId)
        .map((row) => ({
          ...row,
          status: Number(row.status ?? 1),
          createdAt: normalizeTime(row.createdAt)
        }))
        // 本地"删除聊天记录"只记时间点，这里把更早的消息挡掉
        .filter((row) => !isClearedOut(sessionId, row.createdAt))
      nextCursor.value = ''
      hasOlder.value = false
      await scrollToBottom()
      return
    }
    const data = await listMessages({ sessionId, size: 20 })
    messages.value = sortMessages((data?.list || [])
      .map((row) => ({
        ...row,
        status: Number(row.status ?? 1),
        createdAt: normalizeTime(row.createdAt || row.sentAt)
      }))
      .filter((row) => !isClearedOut(sessionId, row.createdAt)))
    nextCursor.value = data?.nextCursor || ''
    hasOlder.value = Boolean(data?.nextCursor)
    pollCursor.value = messages.value.length ? String(messages.value[messages.value.length - 1].seq || '') : ''
    await scrollToBottom()
  } catch (e) {
    // 旧 Mock 会话（如 /chat/3003）在真实后端里不存在，别把 1004 直接摊成红色错误页
    if (HYBRID_MODE && (Number(e?.code) === 1004 || /权限不足|资源归属/.test(e?.message || ''))) {
      showToast('这个会话不存在或不属于当前账号，返回消息列表')
      router.replace('/sessions')
      return
    }
    error.value = e
  } finally {
    loading.value = false
  }
}

async function loadOlder() {
  if (!nextCursor.value) return
  loadingOlder.value = true
  try {
    const data = await listMessages({ sessionId, cursor: nextCursor.value, size: 20 })
    const rows = (data?.list || []).map((row) => ({
      ...row,
      status: Number(row.status ?? 1),
      createdAt: normalizeTime(row.createdAt || row.sentAt)
    }))
    messages.value = sortMessages([...rows, ...messages.value])
    nextCursor.value = data?.nextCursor || ''
    hasOlder.value = Boolean(data?.nextCursor)
  } catch (e) {
    showToast(e.message)
  } finally {
    loadingOlder.value = false
  }
}

async function scrollToBottom() {
  await nextTick()
  if (bodyRef.value) bodyRef.value.scrollTop = bodyRef.value.scrollHeight
}

function makeClientMsgId() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID()
  return `c-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`
}

function appendLocal(temp) {
  messages.value.push(temp)
  scrollToBottom()
}

function findLocal(clientMsgId) {
  return messages.value.find((message) => message.clientMsgId === clientMsgId)
}

async function pushMessage(payload) {
  const clientMsgId = makeClientMsgId()
  if (localMode) {
    const saved = appendLocalMessage(sessionId, {
      senderId: selfId.value,
      ...payload
    })
    if (saved) {
      messages.value.push({ ...saved, status: 1, localOnly: false })
      await scrollToBottom()
    }
    return clientMsgId
  }
  const temp = {
    messageId: `local-${clientMsgId}`,
    clientMsgId,
    senderId: selfId.value,
    createdAt: normalizeTime(new Date().toISOString()),
    status: 0,
    localOnly: true,
    ...payload
  }
  appendLocal(temp)
  try {
    const data = await sendMessage({ sessionId, clientMsgId, ...payload })
    const local = findLocal(clientMsgId)
    if (local) {
      Object.assign(local, {
        messageId: data?.messageId,
        seq: data?.sequence,
        status: Number(data?.status ?? 1),
        localOnly: false
      })
    }
  } catch (e) {
    const local = findLocal(clientMsgId)
    if (local) local.status = 2
  }
  return clientMsgId
}

async function sendText() {
  const content = draft.value.trim()
  if (!content) return
  sending.value = true
  draft.value = ''
  try {
    await pushMessage({ contentType: 1, content })
  } finally {
    sending.value = false
  }
}

async function sendCard() {
  if (!cardForm.bizNo.trim()) {
    showToast('请填写单据编号')
    return
  }
  sendingCard.value = true
  try {
    await pushMessage({ contentType: 3, cardType: Number(cardForm.cardType), bizNo: cardForm.bizNo.trim() })
    cardForm.bizNo = ''
    cardPopup.value = false
  } finally {
    sendingCard.value = false
  }
}

async function onRetry(message) {
  if (!message.clientMsgId) return
  message.status = 0
  try {
    const data = await sendMessage({
      sessionId,
      clientMsgId: message.clientMsgId,
      contentType: Number(message.contentType),
      content: message.content,
      cardType: message.cardType ? Number(message.cardType) : undefined,
      bizNo: message.bizNo || undefined
    })
    Object.assign(message, {
      messageId: data?.messageId,
      seq: data?.sequence,
      status: Number(data?.status ?? 1),
      localOnly: false
    })
  } catch (e) {
    message.status = 2
    showToast(e.message)
  }
}

function withinRecallWindow(message) {
  if (!message.createdAt) return false
  const created = new Date(message.createdAt.replace(' ', 'T')).getTime()
  return Date.now() - created <= 2 * 60 * 1000
}

function onOpenLink(message) {
  if (message?.link) router.push(message.link)
}

async function onMessageTap(message) {
  if (localMode) return
  if (String(message.senderId) !== selfId.value) return
  if (Number(message.status) === 3) return
  if (message.localOnly) return
  if (!withinRecallWindow(message)) return
  try {
    await showDialog({
      title: '撤回消息',
      message: '仅支持发送后 2 分钟内撤回，确认撤回？',
      showCancelButton: true
    })
    await recallMessage(message.messageId)
    message.status = 3
  } catch (e) {
    if (e.code !== 2001) showToast(e.message)
  }
}

function onIncoming(payload) {
  const body = payload?.message ? payload.message : payload
  const incomingSessionId = String(body?.sessionId ?? payload?.sessionId ?? '')
  if (incomingSessionId && incomingSessionId !== sessionId) return
  if (body?.senderId && String(body.senderId) !== selfId.value && !peerId.value) {
    peerId.value = String(body.senderId)
  }
  mergeRows([body])
  scrollToBottom()
}

function startPolling() {
  if (localMode) return
  clearInterval(pollTimer)
  pollTimer = setInterval(async () => {
    if (socketState.value === 'online') return
    try {
      const data = await listMessages({
        sessionId,
        cursor: pollCursor.value || undefined,
        size: 20
      })
      const rows = data?.list || []
      if (rows.length) {
        mergeRows(rows)
        pollCursor.value = String(messages.value[messages.value.length - 1]?.seq || '')
        scrollToBottom()
      }
    } catch (e) {
      socketState.value = 'error'
    }
  }, 5000)
}

function connectSocket() {
  if (localMode) {
    socketState.value = 'local'
    return
  }
  if (mockMode) {
    // Mock 模式本来没有实时通道，不弹"实时连接不可用"，避免误导
    socketState.value = 'mock'
    return
  }
  const token = getAccessToken()
  if (!token) return
  socket = createChatSocket({
    token,
    onMessage: onIncoming,
    onCardUpdate: () => {
      showToast('卡片状态已更新')
    },
    onStateChange: (state) => {
      socketState.value = state
    }
  })
}

/** 置顶 / 免打扰：没有后端接口，直接落本地，消息列表会读这两个标记 */
function onTogglePref({ key, value }) {
  prefs.value = setPrefs(sessionId, { [key]: value })
  if (key === 'pinned') showToast(value ? '已置顶该会话' : '已取消置顶')
  else showToast(value ? '已开启消息免打扰' : '已关闭消息免打扰')
}

async function onToggleBlock(value) {
  const targetId = peerId.value
  if (!targetId) {
    showToast('还没拿到对方信息，稍后再试')
    return
  }
  if (!value) {
    try {
      await removeBlacklist(targetId)
      blocked.value = false
      showToast('已取消屏蔽')
    } catch (e) {
      showToast(e.message || '取消屏蔽失败')
    }
    return
  }
  try {
    await showConfirmDialog({
      title: '屏蔽此人',
      message: '屏蔽后不再接收对方消息，可在「安全中心 - 黑名单」解除。',
      confirmButtonText: '屏蔽'
    })
  } catch (e) {
    return
  }
  try {
    await addBlacklist(targetId)
    blocked.value = true
    showSuccessToast('已屏蔽')
  } catch (e) {
    showToast(e.message || '屏蔽失败')
  }
}

async function onMenuAction(kind) {
  menuShow.value = false
  if (kind === 'refresh') {
    await loadLatest()
    showSuccessToast('已刷新')
    return
  }
  if (kind === 'profile') {
    if (!peerId.value) {
      showToast('还没拿到对方资料')
      return
    }
    // QQ 的做法：点资料直接进个人主页，不再弹一张脱敏名片
    router.push(`/user/${peerId.value}`)
    return
  }
  if (kind === 'members') {
    membersShow.value = true
    return
  }
  if (kind === 'transfer') {
    if (!peerId.value) {
      showToast('暂无可转账的对方')
      return
    }
    router.push({
      path: '/transfer',
      query: { payeeId: peerId.value, payeeName: title.value, sessionId, scene: 1 }
    })
    return
  }
  if (kind === 'report') {
    reportShow.value = true
    return
  }
  if (kind === 'clear') {
    try {
      await showConfirmDialog({
        title: '删除聊天记录',
        message: '只清空本机记录，对方那边仍保留。确认删除？',
        confirmButtonText: '删除'
      })
    } catch (e) {
      return
    }
    clearHistory(sessionId)
    messages.value = []
    showSuccessToast('聊天记录已清空')
    return
  }
  if (kind === 'deleteFriend') {
    if (!peerId.value) {
      showToast('还没拿到对方信息')
      return
    }
    try {
      await showConfirmDialog({
        title: '删除搭子',
        message: '删除后你们将不再是搭子，和对方的单聊会从消息列表移除；\n共同群聊不受影响，对方仍会在群里。\n对方再给你发消息会被拒绝，需要重新互相喜欢才能加回。',
        confirmButtonText: '删除',
        confirmButtonColor: '#ef4444'
      })
    } catch (e) {
      return
    }
    try {
      await deleteFriend(peerId.value)
      removeLocalThread(peerId.value)
      clearHistory(sessionId)
      showSuccessToast('已删除搭子')
      router.replace('/sessions')
    } catch (e) {
      showToast(e.message || '删除失败')
    }
    return
  }
  if (kind === 'quit') {
    await onQuit()
    return
  }
  if (kind === 'dissolve') {
    await onDissolve()
  }
}

function goMarketItem() {
  if (!marketContext.value?.itemId) return
  router.push(`/market/${marketContext.value.itemId}`)
}

/**
 * 陌生人会话里直接加搭子：双向喜欢才会成为搭子（match），
 * 只有我单方面点就只是"申请已发送"，状态不能提前改成好友。
 */
async function onAddFriend() {
  if (!peerId.value || addingFriend.value) return
  addingFriend.value = true
  try {
    const data = await addFriend(peerId.value)
    if (data?.matched) {
      stranger.value = false
      showSuccessToast('已加为搭子')
      if (data.sessionId && String(data.sessionId) !== sessionId) {
        // 后端可能复用了另一条已有单聊，跟着跳过去，避免同一个人的消息被拆成两段
        router.replace(`/chat/${data.sessionId}`)
      }
    } else {
      showToast('已发送搭子申请，等对方也加你后就能长期聊天')
    }
  } catch (e) {
    showToast(e.message || '加搭子失败')
  } finally {
    addingFriend.value = false
  }
}

function openCardPopup() {
  moreShow.value = false
  cardPopup.value = true
}

function openTransferPick() {
  moreShow.value = false
  transferPickShow.value = true
}

function pickPayee(member) {
  transferPickShow.value = false
  const payeeId = String(member.userId || '')
  if (!payeeId) return
  router.push({
    path: '/transfer',
    query: {
      payeeId,
      payeeName: member.nickname || `用户 ${payeeId}`,
      sessionId,
      scene: 1
    }
  })
}

async function onKick(member) {
  try {
    await showDialog({
      title: '踢出成员',
      message: `确定把 ${member.nickname || member.userId} 移出群聊吗？`,
      showCancelButton: true
    })
  } catch (e) {
    return
  }
  try {
    await removeGroupMember(sessionId, member.userId)
    showSuccessToast('已移出')
    membersShow.value = false
    await loadSession()
  } catch (e) {
    showToast(e.message || '操作失败')
  }
}

async function openInvite() {
  inviteShow.value = true
  try {
    const res = await listFriends({ size: 50 })
    const joined = new Set(members.value.map((member) => String(member.userId)))
    inviteCandidates.value = (res?.list || [])
      .map((item) => ({
        userId: String(item.peerUserId || item.userId || ''),
        nickname: item.peerNickname || item.nickname || ''
      }))
      .filter((item) => item.userId && !joined.has(item.userId))
  } catch (e) {
    inviteCandidates.value = []
  }
}

async function onInvite(friend) {
  try {
    await addGroupMembers(sessionId, [friend.userId])
    showSuccessToast('已邀请进群')
    inviteShow.value = false
    await loadSession()
  } catch (e) {
    showToast(e.message || '邀请失败')
  }
}

function onRename() {
  // Vant 的 showDialog 不支持输入框，这里用独立弹层收群名
  renameValue.value = title.value || ''
  renameShow.value = true
}

async function confirmRename() {
  const name = String(renameValue.value || '').trim()
  if (name.length < 2 || name.length > 20) {
    showToast('群名需为 2-20 个字')
    return
  }
  try {
    await renameGroup(sessionId, name)
    title.value = name
    renameShow.value = false
    showSuccessToast('群名已更新')
  } catch (e) {
    showToast(e.message || '修改失败')
  }
}

async function onQuit() {
  try {
    await showDialog({
      title: '退出群聊',
      message: '退出后将不再接收该群消息，确定吗？',
      showCancelButton: true
    })
  } catch (e) {
    return
  }
  try {
    await quitGroup(sessionId)
    showSuccessToast('已退出群聊')
    router.replace('/messages')
  } catch (e) {
    showToast(e.message || '退出失败')
  }
}

async function onDissolve() {
  try {
    await showDialog({
      title: '解散群聊',
      message: '解散后所有成员都无法再查看该群，且不可恢复。',
      showCancelButton: true,
      confirmButtonText: '解散'
    })
  } catch (e) {
    return
  }
  try {
    await dissolveGroup(sessionId)
    showSuccessToast('群聊已解散')
    router.replace('/messages')
  } catch (e) {
    showToast(e.message || '解散失败')
  }
}

/** 点成员进个人主页（自己的头像不跳，避免原地打转） */
function openMember(member) {
  const userId = String(member.userId || '')
  if (!userId || userId === selfId.value) {
    return
  }
  membersShow.value = false
  router.push(`/user/${userId}`)
}

watch(messages, () => scrollToBottom(), { deep: true })

async function loadSession() {
  if (localMode) {
    const thread = getLocalThread(sessionId)
    if (thread) {
      title.value = thread.title || thread.target?.nickname || '搭子'
      peerId.value = String(thread.peerId || thread.target?.userId || '')
      peerAvatar.value = String(thread.target?.avatarUrl || '')
      sessionType.value = Number(thread.type) || 1
    }
    members.value = [
      { userId: selfId.value, nickname: userStore.nickname || '我', role: 1 },
      ...(thread?.target
        ? [{ userId: thread.target.userId, nickname: thread.target.nickname, role: 0 }]
        : [])
    ]
    return
  }
  try {
    const detail = await getSession(sessionId)
    const session = detail?.session || detail || {}
    title.value =
      session.title ||
      session.name ||
      (Number(session.type) === 2 ? '搭子群聊' : '会话')
    sessionType.value = Number(session.type) || 1
    // 后端口径：mate_match 不存在 = 陌生人（删好友后物理删 match，会立刻变回陌生人）
    stranger.value = !isGroupChat.value && session.stranger === true
    members.value = detail?.members || []
    peerAvatar.value = String(session.peerAvatarUrl || session.avatarUrl || '')
    if (members.value.length) {
      const others = members.value.filter((member) => String(member.userId) !== selfId.value)
      // 群聊没有"对方"，peerId 留空，避免菜单/名片作用到随机一个成员
      peerId.value = isGroupChat.value ? '' : String(others[0]?.userId || '')
      if (!peerAvatar.value) peerAvatar.value = String(others[0]?.avatarUrl || '')
      if (Number(session.type) === 1 && peerId.value) {
        try {
          // 补标题是"锦上添花"：失败不能弹全局错误（曾经名片接口未映射，落 Mock 报 1004，
          // 聊天页就莫名弹「无权访问该资源」，看起来像会话本身没权限）
          const data = await getUserCard(peerId.value, { silentError: true })
          const card = data?.card ?? data
          if (card?.nickname) title.value = card.nickname
        } catch (e) {
          try {
            const data = await getUserHomepage(peerId.value, { silentError: true })
            const homepage = data?.homepage ?? data
            if (homepage?.nickname) title.value = homepage.nickname
            else title.value = others[0]?.nickname || '搭子'
          } catch (err) {
            title.value = others[0]?.nickname || '搭子'
          }
        }
      }
    }
  } catch (e) {
    // 会话本身无权访问（别人的会话链接 / 已解散）：明确告知并回列表，不要停在空页面上
    if (e?.code === 1004 || e?.code === 1003001) {
      showToast(e.code === 1004 ? '无权访问该会话，请从消息列表进入' : '该会话已解散或已删除')
      router.replace('/sessions')
      return
    }
    title.value = '会话'
  }
  resolvePeerFromMessages()
}

function resolvePeerFromMessages() {
  if (peerId.value) return
  const peer = messages.value.find(
    (message) => String(message.senderId) !== selfId.value && !message.localOnly
  )
  if (peer) peerId.value = String(peer.senderId)
}

onMounted(async () => {
  // 本地会话只存在于本机存储：链接失效时回消息列表，别停在空会话上
  if (localMode && !getLocalThread(sessionId)) {
    showToast('会话不存在，已返回消息列表')
    router.replace('/sessions')
    return
  }
  await userStore.fetchProfile().catch(() => {})
  await loadLatest()
  resolvePeerFromMessages()
  loadSession()
  connectSocket()
  startPolling()
})

onBeforeUnmount(() => {
  clearInterval(pollTimer)
  socket?.close()
})
</script>

<style scoped>
.chat__offline {
  padding: 6px 16px;
  font-size: 12px;
  color: #ff7d00;
  background: #fff7e8;
}

/* 从闲置详情「聊一聊」进来的，顶部保留商品上下文，点一下回详情 */
.chat__context {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 16px;
  font-size: 12px;
  color: var(--mida-primary);
  background: #fff4ec;
  cursor: pointer;
}

.chat__context-text {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat__stranger {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 16px;
  background: #fff7e8;
  border-bottom: 1px solid rgba(255, 125, 0, 0.14);
}

.chat__stranger-icon {
  flex: none;
  font-size: 18px;
  color: #ff7d00;
}

.chat__stranger-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12px;
  line-height: 1.5;
  color: #8a5a1f;
}

.chat__stranger-text strong {
  font-size: 13px;
  color: #d46b08;
}

.chat__body {
  padding: 12px 16px 90px;
}

.chat__older {
  text-align: center;
  padding-bottom: 10px;
}

.chat__input {
  position: fixed;
  left: 50%;
  right: auto;
  bottom: 0;
  transform: translateX(-50%);
  width: 100%;
  max-width: var(--mida-shell-width);
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 8px 12px calc(8px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid #e5e6eb;
}

.chat__field {
  flex: 1 1 auto;
  /* 必须给 min-width:0：否则 textarea 的默认宽度撑住 flex 项，
     输入区在窄屏/长文本时被挤到看不见，打进去的字也不回显 */
  min-width: 0;
  min-height: 40px;
  padding: 8px 12px;
  background: #f7f8fa;
  border-radius: 10px;
  align-items: center;
}

.chat__field :deep(.van-field__body) {
  width: 100%;
}

.chat__field :deep(.van-field__control) {
  min-height: 24px;
  max-height: 96px;
  line-height: 1.5;
  color: var(--mida-text);
}

/* 桌面端：输入条跟正文一样让出左侧 232px 导航，贴在功能栏右侧；
   移动端维持原来的全宽底部输入栏 */
@media (min-width: 1024px) {
  .chat__input {
    left: calc(50% + 116px);
    width: calc(100% - 232px);
    max-width: calc(var(--mida-shell-width) - 232px);
    border-radius: 14px 14px 0 0;
    box-shadow: 0 -8px 24px rgba(31, 35, 41, 0.06);
  }
}

.chat__popup {
  padding: 16px;
}

.chat__popup-title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 10px;
}

.chat__popup-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 0;
  font-size: 13px;
}

.chat__popup-tip {
  margin: 8px 0 0;
  line-height: 1.6;
}

.chat__members {
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom));
}

.chat__members-title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 10px;
}

.chat__member {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
}

.chat__member-avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: #ffe7d9;
  color: #ff7a45;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.chat__member-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.chat__more {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 4px;
}

.chat__member--clickable:active {
  background: rgba(0, 0, 0, 0.03);
}

.chat__rename-field {
  margin: 12px 0;
  border-radius: 10px;
  background: #f7f8fa;
}

.chat__member-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 14px;
}

.chat__members-tip {
  margin: 10px 0 0;
  line-height: 1.6;
}

</style>
