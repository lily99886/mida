<template>
  <div class="page group-create">
    <van-nav-bar title="发起群聊" left-arrow fixed placeholder @click-left="router.back()">
      <template #right>
        <span
          class="group-create__done"
          :class="{ 'group-create__done--disabled': !selected.length || creating }"
          @click="openNamePopup"
        >
          完成{{ selected.length ? `(${selected.length})` : '' }}
        </span>
      </template>
    </van-nav-bar>

    <div class="section">
      <van-search
        v-model="keyword"
        shape="round"
        placeholder="搜索搭子昵称或用户 ID"
        background="transparent"
      />
      <p class="muted group-create__tip">
        只能拉互相关注的搭子进群。建群后你就是群主，可以在群聊右上角继续拉人或踢人。
      </p>
    </div>

    <div class="section">
      <CursorList
        :fetcher="fetchPage"
        :filter="matchKeyword"
        filtered-empty-text="没有匹配的搭子"
        row-key="userId"
        empty-text="还没有搭子，先去加几个"
      >
        <template #item="{ item }">
          <div
            class="card pick-row"
            :class="{ 'pick-row--on': isSelected(item) }"
            @click="toggle(item)"
          >
            <UserAvatar :src="item.avatarUrl || ''" :name="item.nickname" :size="44" />
            <div class="pick-row__main">
              <div class="pick-row__name">
                {{ item.nickname }}
                <van-tag v-if="item.authLevel" size="mini" plain type="primary">L{{ item.authLevel }}</van-tag>
              </div>
              <div class="muted pick-row__id">ID {{ item.userId }}</div>
            </div>
            <span class="pick-row__check">
              <van-icon v-if="isSelected(item)" name="success" />
            </span>
          </div>
        </template>
        <template #empty>
          <van-button size="small" round type="primary" @click="router.push('/friends/add')">
            去添加搭子
          </van-button>
        </template>
      </CursorList>
    </div>

    <div class="group-create__bar">
      <div class="group-create__picked">
        <template v-if="selected.length">
          <UserAvatar
            v-for="item in selected.slice(0, 5)"
            :key="item.userId"
            :src="item.avatarUrl || ''"
            :name="item.nickname"
            :size="28"
          />
          <span v-if="selected.length > 5" class="group-create__more">+{{ selected.length - 5 }}</span>
        </template>
        <span v-else class="muted">还没有选择搭子</span>
      </div>
      <van-button
        size="small"
        round
        type="primary"
        :disabled="!selected.length"
        @click="openNamePopup"
      >
        下一步
      </van-button>
    </div>

    <van-popup v-model:show="nameShow" position="bottom" round>
      <div class="group-create__popup">
        <div class="group-create__popup-title">给群聊起个名字</div>
        <van-field
          v-model="groupName"
          maxlength="20"
          show-word-limit
          placeholder="2-20 个字，例如：周五火锅局"
          class="group-create__field"
        />
        <p class="muted group-create__popup-tip">
          群成员：你 + {{ selected.map((item) => item.nickname).join('、') || '（未选择）' }}
        </p>
        <div class="group-create__popup-actions">
          <van-button block round @click="nameShow = false">取消</van-button>
          <van-button block round type="primary" :loading="creating" @click="onCreate">创建群聊</van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { createGroupSession } from '@/api/im'
import { listFriends } from '@/api/friend'
import { filterFriends, normalizeMatch } from '@/utils/friendList'
import { GROUP_MEMBER_MAX, suggestGroupName, validateGroupName } from '@/utils/group'

const router = useRouter()
const keyword = ref('')
const selected = ref([])
const nameShow = ref(false)
const groupName = ref('')
const creating = ref(false)

async function fetchPage({ cursor, size }) {
  const page = await listFriends({ cursor, size })
  return {
    list: (page?.list || []).map((item) => normalizeMatch(item)),
    nextCursor: page?.nextCursor || '',
    hasMore: typeof page?.hasMore === 'boolean' ? page.hasMore : Boolean(page?.nextCursor)
  }
}

function matchKeyword(item) {
  return filterFriends([item], keyword.value).length > 0
}

function isSelected(item) {
  return selected.value.some((row) => row.userId === item.userId)
}

function toggle(item) {
  if (isSelected(item)) {
    selected.value = selected.value.filter((row) => row.userId !== item.userId)
    return
  }
  if (selected.value.length >= GROUP_MEMBER_MAX - 1) {
    showToast(`一个群最多 ${GROUP_MEMBER_MAX} 人`)
    return
  }
  selected.value = [...selected.value, item]
}

/** 默认群名取前三位搭子昵称，用户还能改，省掉"必填"卡住流程 */
const suggestedName = computed(() => suggestGroupName(selected.value.map((item) => item.nickname)))

function openNamePopup() {
  if (!selected.value.length) {
    showToast('请至少选择一位搭子')
    return
  }
  if (!groupName.value.trim()) groupName.value = suggestedName.value
  nameShow.value = true
}

async function onCreate() {
  const check = validateGroupName(groupName.value)
  if (!check.ok) {
    showToast(check.message)
    return
  }
  const name = check.value
  creating.value = true
  try {
    const data = await createGroupSession({
      name,
      // 必须传字符串：19 位雪花号过 Number() 会丢精度（...849 → ...848），
      // 建群时就会把根本不存在的用户 ID 写进成员表，后面拉人/群成员全乱。
      memberIds: selected.value.map((item) => String(item.userId))
    })
    const sessionId = data?.sessionId
    nameShow.value = false
    showSuccessToast('群聊已创建')
    if (sessionId) {
      router.replace(`/chat/${sessionId}`)
    } else {
      router.replace('/sessions')
    }
  } catch (e) {
    showToast(e.message || '建群失败')
  } finally {
    creating.value = false
  }
}
</script>

<style scoped>
.group-create {
  padding-bottom: 84px;
}

.group-create__done {
  font-size: 14px;
  color: var(--mida-primary);
}

.group-create__done--disabled {
  color: #c9cdd4;
}

.group-create__tip {
  margin: 0 4px;
  font-size: 12px;
  line-height: 1.6;
}

.pick-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
}

.pick-row__main {
  flex: 1;
  min-width: 0;
}

.pick-row__name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pick-row__id {
  margin-top: 3px;
  font-size: 12px;
}

.pick-row__check {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 1.5px solid #d5d9e0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 13px;
  flex: none;
}

.pick-row--on {
  border-color: rgba(244, 81, 30, 0.45);
  background: #fff8f4;
}

.pick-row--on .pick-row__check {
  background: var(--mida-primary);
  border-color: var(--mida-primary);
}

.group-create__bar {
  position: fixed;
  left: calc(var(--mida-shell-left) + var(--mida-nav-width));
  right: var(--mida-shell-left);
  bottom: 0;
  width: auto;
  max-width: none;
  transform: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px calc(10px + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1px solid var(--mida-border);
  z-index: 10;
}

.group-create__picked {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
  font-size: 12px;
}

.group-create__more {
  font-size: 12px;
  color: var(--mida-text-weak);
}

.group-create__popup {
  padding: 18px 16px calc(18px + env(safe-area-inset-bottom));
}

.group-create__popup-title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 12px;
}

.group-create__field {
  border-radius: 10px;
  background: #f7f8fa;
}

.group-create__popup-tip {
  margin: 10px 0 0;
  font-size: 12px;
  line-height: 1.6;
}

.group-create__popup-actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}
</style>
