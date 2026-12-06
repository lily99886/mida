<template>
  <van-popup
    :show="show"
    :position="narrow ? 'bottom' : 'top'"
    round
    class="chat-menu"
    :class="{ 'chat-menu--drop': !narrow }"
    @update:show="(value) => emit('update:show', value)"
  >
    <div class="chat-menu__body">
      <div class="chat-menu__head">
        <UserAvatar :src="avatar" :name="title" :size="44" :icon="isGroup ? 'friends-o' : ''" />
        <div class="chat-menu__who">
          <strong>{{ title }}</strong>
          <span>{{ isGroup ? '群聊设置' : '聊天设置' }}</span>
        </div>
        <van-icon name="cross" class="chat-menu__close" @click="emit('update:show', false)" />
      </div>

      <!-- 第一组：轻量开关，点一下即时生效，不需要二次确认 -->
      <div class="chat-menu__group">
        <label class="chat-menu__row">
          <span>设为置顶</span>
          <van-switch
            :model-value="pinned"
            size="22px"
            @update:model-value="(value) => emit('toggle', { key: 'pinned', value })"
          />
        </label>
        <label class="chat-menu__row">
          <span>消息免打扰</span>
          <van-switch
            :model-value="muted"
            size="22px"
            @update:model-value="(value) => emit('toggle', { key: 'muted', value })"
          />
        </label>
      </div>

      <div v-if="!isGroup" class="chat-menu__group">
        <button type="button" class="chat-menu__row" @click="emit('action', 'profile')">
          <span>查看资料</span>
          <van-icon name="arrow" />
        </button>
        <label class="chat-menu__row">
          <span>屏蔽此人<em class="chat-menu__hint">不再接收对方消息</em></span>
          <van-switch :model-value="blocked" size="22px" @update:model-value="onBlockSwitch" />
        </label>
        <button type="button" class="chat-menu__row" @click="emit('action', 'transfer')">
          <span>给对方转账</span>
          <van-icon name="arrow" />
        </button>
      </div>

      <div v-else class="chat-menu__group">
        <button type="button" class="chat-menu__row" @click="emit('action', 'members')">
          <span>群成员</span>
          <span class="chat-menu__value">{{ memberCount }} 人<van-icon name="arrow" /></span>
        </button>
      </div>

      <div class="chat-menu__group">
        <button type="button" class="chat-menu__row" @click="emit('action', 'refresh')">
          <span>刷新消息</span>
          <span class="chat-menu__value">拉取最新<van-icon name="arrow" /></span>
        </button>
        <button type="button" class="chat-menu__row" @click="emit('action', 'clear')">
          <span>删除聊天记录</span>
          <span class="chat-menu__value">仅本机<van-icon name="arrow" /></span>
        </button>
        <button
          v-if="!isGroup && isFriend"
          type="button"
          class="chat-menu__row chat-menu__row--danger"
          @click="emit('action', 'deleteFriend')"
        >
          <span>删除搭子</span>
        </button>
        <button
          v-else
          type="button"
          class="chat-menu__row chat-menu__row--danger"
          @click="emit('action', isAdmin ? 'dissolve' : 'quit')"
        >
          <span>{{ isAdmin ? '解散群聊' : '退出群聊' }}</span>
        </button>
      </div>

      <button type="button" class="chat-menu__report" @click="emit('action', 'report')">
        被骚扰了？举报{{ isGroup ? '该群' : '该用户' }}
      </button>
    </div>
  </van-popup>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import UserAvatar from './UserAvatar.vue'

defineProps({
  show: { type: Boolean, default: false },
  title: { type: String, default: '会话' },
  avatar: { type: String, default: '' },
  isGroup: { type: Boolean, default: false },
  isAdmin: { type: Boolean, default: false },
  // 陌生人会话没有搭子关系，菜单里不能出现「删除搭子」
  isFriend: { type: Boolean, default: true },
  memberCount: { type: Number, default: 0 },
  pinned: { type: Boolean, default: false },
  muted: { type: Boolean, default: false },
  blocked: { type: Boolean, default: false }
})

const emit = defineEmits(['update:show', 'toggle', 'action', 'block'])

// 手机端用底部抽屉，桌面端改成贴在屏幕右上角的下拉面板（和 QQ 一致）
const narrow = ref(true)
let media = null
function syncNarrow(event) {
  narrow.value = event.matches
}

onMounted(() => {
  media = window.matchMedia('(max-width: 767px)')
  narrow.value = media.matches
  media.addEventListener('change', syncNarrow)
})

onBeforeUnmount(() => {
  media?.removeEventListener('change', syncNarrow)
})

function onBlockSwitch(value) {
  emit('block', Boolean(value))
}
</script>

<style scoped>
/* 手机端：底部抽屉，居中收窄 */
.chat-menu {
  left: 0;
  right: 0;
  margin: 0 auto;
  width: 420px;
  max-width: 94vw;
  max-height: 86vh;
  overflow-y: auto;
  background: #f2f3f5;
}

/* 桌面端：贴屏幕右上角的下拉面板，从标题栏下方展开 */
.chat-menu--drop {
  left: auto;
  /* 和页头右侧 28px 内边距对齐，面板右边缘正好压住三个点按钮 */
  right: 28px;
  top: 66px;
  margin: 0;
  width: 300px;
  max-width: 300px;
  max-height: calc(100vh - 88px);
  border-radius: 14px;
  box-shadow: 0 16px 44px rgba(20, 25, 35, 0.18);
}

.chat-menu__body {
  padding: 16px 14px calc(18px + env(safe-area-inset-bottom));
}

.chat-menu__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 2px 4px 12px;
}

.chat-menu__who {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.chat-menu__who strong {
  font-size: 15px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-menu__who span {
  font-size: 11.5px;
  color: var(--mida-text-weak);
}

.chat-menu__close {
  flex: none;
  font-size: 17px;
  color: var(--mida-text-weak);
  cursor: pointer;
}

.chat-menu__group {
  margin-bottom: 10px;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
}

.chat-menu__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  width: 100%;
  padding: 14px 14px;
  border: none;
  background: transparent;
  color: var(--mida-text);
  font-size: 14.5px;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
}

.chat-menu__row + .chat-menu__row {
  border-top: 1px solid rgba(31, 35, 41, 0.055);
}

.chat-menu__row:active {
  background: #f7f8fa;
}

.chat-menu__row > span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.chat-menu__hint {
  font-size: 11.5px;
  font-style: normal;
  color: var(--mida-text-weak);
}

.chat-menu__value {
  font-size: 12.5px;
  color: var(--mida-text-weak);
}

.chat-menu__row--danger span {
  color: var(--mida-danger);
}

.chat-menu__report {
  display: block;
  width: 100%;
  margin-top: 14px;
  padding: 6px;
  border: none;
  background: transparent;
  color: #2f6fed;
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
</style>
