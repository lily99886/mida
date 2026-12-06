<template>
  <div class="page friends">
    <van-nav-bar title="我的搭子" fixed placeholder>
      <template #right>
        <span class="friends__link" @click="router.push('/friends/add')">添加</span>
      </template>
    </van-nav-bar>

    <div class="section">
      <van-search
        v-model="keyword"
        shape="round"
        placeholder="搜索昵称或用户 ID"
        background="transparent"
      />
      <p class="muted friends__tip">
        搭子 = 双方互相加过的人。在附近或滑卡里点“加搭子”，对方也加你之后就会出现在这里。
      </p>
    </div>

    <div class="section">
      <CursorList
        ref="listRef"
        :fetcher="fetchPage"
        :filter="matchKeyword"
        filtered-empty-text="没有找到这个搭子"
        row-key="userId"
        empty-text="还没有搭子，去附近或滑卡加一个"
      >
        <template #item="{ item }">
          <div class="card friend-item" @click="openCard(item)">
            <UserAvatar :src="item.avatarUrl || ''" :name="item.nickname" :size="46" />
            <div class="friend-item__main">
              <div class="friend-item__name">
                <span>{{ item.nickname }}</span>
                <van-tag v-if="item.authLevel" size="mini" plain type="primary">L{{ item.authLevel }}</van-tag>
              </div>
              <div class="muted friend-item__sub">
                已互相关注<template v-if="matchedAtText(item.createdAt)"> · {{ matchedAtText(item.createdAt) }} 加的</template>
              </div>
            </div>
            <div class="friend-item__actions">
              <van-button
                size="mini"
                round
                type="primary"
                @click.stop="onAction(item)"
              >
                发消息
              </van-button>
              <van-button size="mini" round plain type="primary" @click.stop="onTransfer(item)">
                转账
              </van-button>
              <van-button size="mini" round plain @click.stop="onDelete(item)">
                删除
              </van-button>
            </div>
          </div>
        </template>
      </CursorList>
    </div>

    <div v-if="pending.length" class="section">
      <div class="card">
        <div class="friends__pending-title">已发送的申请（{{ pending.length }}）</div>
        <div v-for="item in pending" :key="item.userId" class="friends__pending-row">
          <span>{{ item.nickname || `用户 ${item.userId}` }}</span>
          <span class="muted">等对方回应</span>
        </div>
        <p class="muted friends__tip">对方也加你后会出现在上面的搭子里。</p>
      </div>
    </div>

    <div class="section friends__footer">
      <van-button block round type="primary" icon="plus" @click="router.push('/friends/add')">
        添加搭子
      </van-button>
    </div>

    <TabBar />
    <UserCardPopup v-model:show="cardShow" :user-id="cardUserId" />
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast, showSuccessToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import TabBar from '@/components/TabBar.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import UserCardPopup from '@/components/UserCardPopup.vue'
import { deleteFriend, listFriends } from '@/api/friend'
import { normalizeMatch, filterFriends, matchedAtText } from '@/utils/friendList'
import { loadFriendRequests } from '@/utils/friendRequests'
import { ensureLocalThread, isRealSessionId, removeLocalThread } from '@/utils/localChat'

const router = useRouter()
const keyword = ref('')
const listRef = ref(null)
const pending = ref(loadFriendRequests())
const cardShow = ref(false)
const cardUserId = ref('')

async function fetchPage({ cursor, size }) {
  const page = await listFriends({ cursor, size })
  const rows = (page?.list || []).map((item) => ({
    ...normalizeMatch(item),
    // 列表里拿不到等级时退回 0，点开名片仍能看到真实等级
    authLevel: Number(item.authLevel || 0)
  }))
  // 后端没有好友/建会话接口时，先把 Mock 搭子落成本地会话，消息页就能直接看到他们
  rows.forEach((item) => {
    if (!isRealSessionId(item.sessionId)) ensureLocalThread(item)
  })
  return {
    list: rows,
    nextCursor: page?.nextCursor || '',
    hasMore: typeof page?.hasMore === 'boolean' ? page.hasMore : Boolean(page?.nextCursor)
  }
}

function matchKeyword(item) {
  return filterFriends([item], keyword.value).length > 0
}

function openCard(item) {
  cardUserId.value = String(item.userId)
  cardShow.value = true
}

function onAction(item) {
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

/**
 * 删除搭子：与聊天页的"删除搭子"同一语义（微信里从通讯录删和从聊天删是一回事）。
 * 后端会归档两人的单聊、解除双向关注；前端还要清掉 localStorage 里的本地会话，
 * 否则消息列表会一直挂着一条"还没聊过"的假会话（删了还在的根因）。
 * 群聊不受影响：退出的只是单聊关系，共同群里的成员身份保留。
 */
async function onDelete(item) {
  try {
    await showConfirmDialog({
      title: `删除 ${item.nickname}？`,
      message: '删除后你们将不再是搭子，和对方的单聊会从消息列表移除；\n共同群聊不受影响，对方仍会在群里。\n对方再给你发消息会被拒绝，需要重新互相喜欢才能加回。',
      confirmButtonText: '删除',
      confirmButtonColor: '#ef4444'
    })
  } catch (e) {
    return
  }
  try {
    await deleteFriend(item.userId)
    removeLocalThread(item.userId)
    showSuccessToast('已删除搭子')
    listRef.value?.refresh?.()
  } catch (e) {
    showToast(e.message || '删除失败，请稍后再试')
  }
}
</script>

<style scoped>
.friends__link {
  color: var(--mida-primary);
  font-size: 13px;
}

.friends__tip {
  margin: 0 4px;
  line-height: 1.6;
}

.friend-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
}

.friend-item__avatar {
  width: 46px;
  height: 46px;
  border-radius: 50%;
  background: #ffe7d9;
  color: #ff7a45;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.friend-item__main {
  flex: 1;
  min-width: 0;
}

.friend-item__actions {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.friend-item__name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
}

.friend-item__sub {
  margin-top: 4px;
  font-size: 12px;
}

.friends__pending-title {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 8px;
}

.friends__pending-row {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 0;
  font-size: 13px;
}

.friends__footer {
  padding-bottom: 12px;
}
</style>
