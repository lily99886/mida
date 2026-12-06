<template>
  <div class="page homepage">
    <van-nav-bar title="个人主页" left-arrow fixed placeholder @click-left="router.back()">
      <template #right>
        <span v-if="isSelf" class="homepage__edit-link" @click="openEditor">编辑主页</span>
        <van-icon v-else name="ellipsis" class="homepage__more" @click="moreShow = true" />
      </template>
    </van-nav-bar>

    <StateView :loading="loading" :error="error" :empty="false" @retry="load">
      <template v-if="homepage">
        <div class="section homepage__hero-wrap">
          <div class="homepage__hero" :style="{ background: theme.background }">
            <span class="homepage__orb homepage__orb--one" />
            <span class="homepage__orb homepage__orb--two" />

            <div class="homepage__identity">
              <UserAvatar
                :src="homepage.avatarUrl || ''"
                :name="displayName"
                :size="72"
                class="homepage__avatar"
              />
              <div class="homepage__identity-main">
                <div class="homepage__name-row">
                  <strong>{{ displayName }}</strong>
                  <van-tag type="primary" plain round>L{{ homepage.authLevel || 1 }}</van-tag>
                  <span v-if="homepage.schoolName" class="homepage__school">{{ homepage.schoolName }}</span>
                </div>
                <p class="homepage__signature">
                  {{ homepage.signature || homepage.config?.signature || '还没写签名，先看看 TA 的动态吧。' }}
                </p>
                <div v-if="tags.length" class="homepage__hero-tags">
                  <span v-for="tag in tags" :key="tag">#{{ tag }}</span>
                </div>
              </div>
            </div>

            <div class="homepage__stats">
              <button type="button" class="homepage__stat" @click="activeTab = 'about'">
                <strong>{{ homepage.followingCount || 0 }}</strong>
                <span>关注</span>
              </button>
              <button type="button" class="homepage__stat" @click="activeTab = 'about'">
                <strong>{{ homepage.followerCount || 0 }}</strong>
                <span>粉丝</span>
              </button>
              <button type="button" class="homepage__stat" @click="activeTab = 'posts'">
                <strong>{{ posts.length }}</strong>
                <span>动态</span>
              </button>
              <button type="button" class="homepage__stat" @click="activeTab = 'goods'">
                <strong>{{ goods.length }}</strong>
                <span>闲置</span>
              </button>
            </div>

            <div class="homepage__actions">
              <template v-if="!isSelf">
                <van-button
                  size="small"
                  round
                  :type="following ? 'default' : 'primary'"
                  :plain="following"
                  :loading="followLoading"
                  @click="toggleFollow"
                >
                  {{ following ? '已关注' : '+ 关注' }}
                </van-button>
                <van-button size="small" round plain icon="chat-o" :loading="chatLoading" @click="goChat">打招呼</van-button>
                <van-button size="small" round plain icon="share-o" @click="shareHomepage">分享</van-button>
              </template>
              <template v-else>
                <van-button size="small" round plain type="primary" icon="edit" @click="goPublish">
                  发动态
                </van-button>
                <van-button size="small" round plain icon="setting-o" @click="openEditor">
                  主页配置
                </van-button>
                <van-button size="small" round plain icon="shop-o" @click="router.push('/market/publish')">
                  卖闲置
                </van-button>
              </template>
            </div>
          </div>
        </div>

        <div class="homepage__body">
          <main class="homepage__main">
            <div class="homepage__tabs">
              <button
                v-for="tab in TABS"
                :key="tab.value"
                type="button"
                :class="{ 'is-active': activeTab === tab.value }"
                @click="activeTab = tab.value"
              >
                {{ tab.label }}
                <span v-if="tab.count !== undefined">{{ tab.count }}</span>
              </button>
            </div>

            <div v-if="activeTab === 'posts'" class="homepage__grid">
              <PostCard
                v-for="post in posts"
                :key="post.postId"
                :post="post"
                :show-author="false"
                @open="router.push(`/post/${post.postId}`)"
                @like="toggleLike"
                @collect="toggleCollect"
                @comment="router.push(`/post/${post.postId}`)"
              />
              <div v-if="!posts.length" class="homepage__empty card">
                <van-empty :description="isSelf ? '你还没发过动态，发一条试试' : 'TA 还没有发过动态'" />
                <van-button v-if="isSelf" size="small" type="primary" plain @click="goPublish">发动态</van-button>
              </div>
            </div>

            <div v-else-if="activeTab === 'goods'" class="homepage__goods">
              <div
                v-for="item in goods"
                :key="item.goodsId || item.itemId"
                class="card homepage__goods-card"
                @click="router.push(`/market/${item.goodsId || item.itemId}`)"
              >
                <div class="homepage__goods-cover">
                  <van-image v-if="item.images?.[0] || item.imageUrl" :src="item.images?.[0] || item.imageUrl" fit="cover" />
                  <van-icon v-else name="shop-o" />
                </div>
                <div class="homepage__goods-main">
                  <strong>{{ item.title }}</strong>
                  <span class="muted">{{ item.category || '闲置' }} · {{ item.condition || '成色未知' }}</span>
                  <div class="homepage__goods-price">¥{{ Number(item.price || 0).toFixed(2) }}</div>
                </div>
                <van-tag v-if="Number(item.status) !== 1" plain class="homepage__goods-sold">已售</van-tag>
              </div>
              <div v-if="!goods.length" class="homepage__empty card">
                <van-empty :description="isSelf ? '还没有在售闲置，去发一件' : 'TA 还没有在售闲置'" />
                <van-button
                  v-if="isSelf"
                  size="small"
                  type="primary"
                  plain
                  @click="router.push('/market/publish')"
                >
                  卖闲置
                </van-button>
              </div>
            </div>

            <div v-else class="card homepage__about">
              <div class="card__title">关于{{ isSelf ? '我' : ' TA ' }}</div>
              <div class="homepage__about-grid">
                <div class="homepage__about-item">
                  <span>学校</span>
                  <strong>{{ homepage.schoolName || '未公开' }}</strong>
                </div>
                <div class="homepage__about-item">
                  <span>认证等级</span>
                  <strong>L{{ homepage.authLevel || 1 }}</strong>
                </div>
                <div class="homepage__about-item">
                  <span>信用分</span>
                  <strong>{{ homepage.creditScore ?? '—' }}</strong>
                </div>
                <div class="homepage__about-item">
                  <span>搭子</span>
                  <strong>{{ homepage.friendCount ?? '—' }}</strong>
                </div>
                <div class="homepage__about-item">
                  <span>加入时间</span>
                  <strong>{{ joinedText }}</strong>
                </div>
                <div class="homepage__about-item">
                  <span>最近活跃</span>
                  <strong>{{ activeText }}</strong>
                </div>
              </div>
              <div v-if="tags.length" class="homepage__about-tags">
                <span class="muted">常出没</span>
                <van-tag v-for="tag in tags" :key="tag" plain type="primary" size="medium">{{ tag }}</van-tag>
              </div>
              <p class="muted homepage__about-tip">
                资料由本人填写与认证信息组成，距离与联系方式不会公开展示。
              </p>
            </div>
          </main>

          <aside class="homepage__side">
            <div class="card homepage__side-card">
              <div class="homepage__side-title">主页人气</div>
              <div class="homepage__side-stats">
                <div><strong>{{ homepage.likesReceived ?? 0 }}</strong><span>获赞</span></div>
                <div><strong>{{ homepage.visitCount ?? 0 }}</strong><span>访客</span></div>
                <div><strong>{{ homepage.friendCount ?? 0 }}</strong><span>搭子</span></div>
              </div>
              <p class="muted homepage__side-tip">
                本周有 {{ weeklyVisit }} 人看过这个主页，多互动更容易被推荐。
              </p>
            </div>

            <div class="card homepage__side-card">
              <div class="homepage__side-title">最近发布</div>
              <div v-if="recentItems.length" class="homepage__recent">
                <button
                  v-for="item in recentItems"
                  :key="item.key"
                  type="button"
                  class="homepage__recent-row"
                  @click="activeTab = item.tab"
                >
                  <van-icon :name="item.icon" />
                  <span>{{ item.text }}</span>
                </button>
              </div>
              <p v-else class="muted homepage__side-tip">还没有内容，等第一条动态。</p>
            </div>

            <div v-if="!isSelf" class="card homepage__side-card">
              <div class="homepage__side-title">互动</div>
              <div class="homepage__side-actions">
                <van-button block round size="small" type="primary" :loading="followLoading" @click="toggleFollow">
                  {{ following ? '已关注，继续加油' : '关注 TA，看最新动态' }}
                </van-button>
                <van-button
                  v-if="isFriend"
                  block
                  round
                  size="small"
                  plain
                  icon="chat-o"
                  :loading="chatLoading"
                  @click="goChat"
                >
                  发消息打个招呼
                </van-button>
                <p v-else class="muted homepage__side-tip">
                  未加搭子：只能从 TA 发布的闲置点「聊一聊」发起沟通，互相加搭子后才能在这里聊。
                </p>
                <van-button block round size="small" plain @click="moreShow = true">举报 / 屏蔽</van-button>
              </div>
            </div>
          </aside>
        </div>
      </template>
    </StateView>

    <van-action-sheet
      v-model:show="moreShow"
      :actions="moreActions"
      cancel-text="取消"
      @select="onMoreSelect"
    />

    <van-popup v-model:show="editorVisible" position="bottom" round :style="{ maxHeight: '86vh' }">
      <div class="homepage-editor">
        <div class="homepage-editor__head">
          <strong>编辑主页</strong>
          <van-icon name="cross" @click="editorVisible = false" />
        </div>

        <div class="homepage-editor__field">
          <label>个性签名</label>
          <van-field
            v-model="editSignature"
            type="textarea"
            rows="2"
            autosize
            maxlength="100"
            show-word-limit
            placeholder="一句话介绍自己，比如“周末都在球场”"
          />
        </div>

        <div class="homepage-editor__field">
          <label>兴趣标签<em class="muted">最多 6 个，用空格或逗号分开</em></label>
          <van-field v-model="editTags" maxlength="40" placeholder="例如：羽毛球 骑行 摄影" />
        </div>

        <div class="homepage-editor__field">
          <label>主页封面</label>
          <div class="homepage-editor__themes">
            <button
              v-for="item in COVER_THEMES"
              :key="item.key"
              type="button"
              :class="{ 'is-active': editTheme === item.key }"
              :style="{ background: item.background }"
              @click="editTheme = item.key"
            >
              <span>{{ item.name }}</span>
              <van-icon v-if="editTheme === item.key" name="success" />
            </button>
          </div>
        </div>

        <div class="homepage-editor__field">
          <label>内容顺序</label>
          <div class="homepage-editor__orders">
            <button
              type="button"
              :class="{ 'is-active': editOrder === 'posts-first' }"
              @click="editOrder = 'posts-first'"
            >
              <strong>动态在前</strong>
              <span>先看日常，再看闲置</span>
            </button>
            <button
              type="button"
              :class="{ 'is-active': editOrder === 'goods-first' }"
              @click="editOrder = 'goods-first'"
            >
              <strong>闲置在前</strong>
              <span>先看货，再看动态</span>
            </button>
          </div>
        </div>

        <div class="homepage-editor__foot">
          <van-button block round type="primary" :loading="saving" @click="saveConfig">保存</van-button>
        </div>
      </div>
    </van-popup>

    <ReportPopup v-model:show="reportShow" :target-type="1" :target-id="viewedUserId" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import StateView from '@/components/StateView.vue'
import PostCard from '@/components/PostCard.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import ReportPopup from '@/components/ReportPopup.vue'
import {
  collectPost,
  followUser,
  getUserHomepage,
  likePost,
  uncollectPost,
  unfollowUser,
  unlikePost,
  updateHomepageConfig
} from '@/api/social'
import { addBlacklist, createSession } from '@/api/im'
import {
  COVER_THEMES,
  coverThemeOf,
  formatPostTime,
  homepageOrderOf,
  orderModules
} from '@/constants/social'
import { ensureLocalThread } from '@/utils/localChat'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const homepage = ref(null)
const loading = ref(false)
const error = ref(null)
const following = ref(false)
const followLoading = ref(false)
const activeTab = ref('posts')
const editorVisible = ref(false)
const saving = ref(false)
const editSignature = ref('')
const editTags = ref('')
const editTheme = ref(COVER_THEMES[0].key)
const editOrder = ref('posts-first')
const moreShow = ref(false)
const reportShow = ref(false)
const busyKey = ref('')
const chatLoading = ref(false)

const viewedUserId = computed(() => String(route.params.id || ''))
const isSelf = computed(
  () => Boolean(viewedUserId.value) && viewedUserId.value === String(userStore.userId || '')
)
const theme = computed(() => coverThemeOf(homepage.value?.config?.coverKey))
// 后端字段缺失时不再拼出「用户 undefined」，直接退回中性称呼
const displayName = computed(() => {
  const data = homepage.value
  return data?.nickname || `搭子 ${viewedUserId.value.slice(-4) || ''}`.trim()
})
const tags = computed(() => {
  const list = homepage.value?.tags || homepage.value?.config?.tags || []
  return Array.isArray(list) ? list.filter(Boolean).slice(0, 6) : []
})
const posts = computed(() => homepage.value?.posts || [])
const goods = computed(() => homepage.value?.goods || [])

const TABS = computed(() => [
  { value: 'posts', label: '动态', count: posts.value.length },
  { value: 'goods', label: '闲置', count: goods.value.length },
  { value: 'about', label: '关于' }
])

const joinedText = computed(() => dateText(homepage.value?.joinedAt))
const activeText = computed(() => {
  const value = homepage.value?.lastActiveAt
  if (!value) return '—'
  const text = formatPostTime(value)
  return text || '—'
})
const weeklyVisit = computed(() => Math.max(1, Math.round(Number(homepage.value?.visitCount || 0) / 4)))

/**
 * 是否已经是搭子：后端 HomepageVO.friend 明确给出（mate_match 是否存在）。
 * 只有明确 false 才当成陌生人；Mock 老数据没有这个字段时保持可用（不当成 false）。
 */
const isFriend = computed(() => homepage.value?.friend !== false)

const recentItems = computed(() => {
  const rows = []
  const latestPost = posts.value[0]
  const latestGoods = goods.value[0]
  if (latestPost) {
    rows.push({
      key: 'post',
      icon: 'notes-o',
      tab: 'posts',
      text: `动态 · ${String(latestPost.content || '').slice(0, 16) || '查看全部'}`
    })
  }
  if (latestGoods) {
    rows.push({
      key: 'goods',
      icon: 'shop-o',
      tab: 'goods',
      text: `闲置 · ${latestGoods.title || '在售商品'}`
    })
  }
  return rows
})

const moreActions = computed(() => [
  { name: '分享主页', value: 'share' },
  { name: '举报该用户', value: 'report', color: '#ff7d00' },
  { name: '屏蔽该用户', value: 'block', color: '#f53f3f' }
])

function dateText(value) {
  if (!value) return '—'
  const text = String(value)
  return text.length >= 10 ? text.slice(0, 10) : text
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const data = await getUserHomepage(viewedUserId.value)
    homepage.value = data?.homepage ?? data
    following.value = Boolean(homepage.value?.following)
    const order = homepageOrderOf(homepage.value?.config)
    activeTab.value = order === 'goods-first' ? 'goods' : 'posts'
  } catch (e) {
    error.value = e
  } finally {
    loading.value = false
  }
}

async function toggleFollow() {
  if (!homepage.value || followLoading.value) return
  if (isSelf.value) {
    showToast('这是你自己的主页')
    return
  }
  followLoading.value = true
  try {
    const targetId = homepage.value.userId || viewedUserId.value
    const result = following.value ? await unfollowUser(targetId) : await followUser(targetId)
    following.value = Boolean(result?.followed ?? !following.value)
    homepage.value.followerCount = Math.max(
      0,
      Number(homepage.value.followerCount || 0) + (following.value ? 1 : -1)
    )
    showToast(following.value ? '已关注' : '已取消关注')
  } catch (e) {
    showToast(e.message || '关注失败')
  } finally {
    followLoading.value = false
  }
}

/** 动态点赞/收藏：主页里直接能互动，不用点进详情 */
async function toggleLike(post) {
  if (busyKey.value) return
  busyKey.value = `like-${post.postId}`
  try {
    const result = post.liked ? await unlikePost(post.postId) : await likePost(post.postId)
    post.liked = Boolean(result?.liked ?? !post.liked)
    post.likeCount = Number(result?.likeCount ?? post.likeCount ?? 0)
    if (post.liked && homepage.value) {
      homepage.value.likesReceived = Number(homepage.value.likesReceived || 0) + 1
    }
  } catch (e) {
    showToast(e.message || '点赞失败')
  } finally {
    busyKey.value = ''
  }
}

async function toggleCollect(post) {
  if (busyKey.value) return
  busyKey.value = `collect-${post.postId}`
  try {
    const result = post.collected ? await uncollectPost(post.postId) : await collectPost(post.postId)
    post.collected = Boolean(result?.collected ?? !post.collected)
    post.collectCount = Number(result?.collectCount ?? 0)
  } catch (e) {
    showToast(e.message || '收藏失败')
  } finally {
    busyKey.value = ''
  }
}

function openEditor() {
  if (Number(userStore.authLevel || 1) < 2) {
    showToast('编辑主页需要 L2 实名认证')
    return
  }
  editSignature.value = homepage.value?.config?.signature || homepage.value?.signature || ''
  editTags.value = tags.value.join(' ')
  editTheme.value = homepage.value?.config?.coverKey || COVER_THEMES[0].key
  editOrder.value = homepageOrderOf(homepage.value?.config)
  editorVisible.value = true
}

async function saveConfig() {
  saving.value = true
  try {
    const modules = orderModules(editOrder.value)
    const tagList = editTags.value
      .split(/[\s,，、]+/)
      .map((item) => item.trim())
      .filter(Boolean)
      .slice(0, 6)
    await updateHomepageConfig({
      coverKey: editTheme.value,
      signature: editSignature.value.trim(),
      modulesJson: { modules, order: modules },
      tags: tagList
    })
    homepage.value.config = {
      ...(homepage.value.config || {}),
      coverKey: editTheme.value,
      signature: editSignature.value.trim(),
      modulesJson: { modules, order: modules },
      tags: tagList
    }
    homepage.value.signature = editSignature.value.trim()
    homepage.value.tags = tagList
    editorVisible.value = false
    showToast('主页已更新')
  } catch (e) {
    showToast(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

function goPublish() {
  if (Number(userStore.authLevel || 1) < 2) {
    showToast('发动态需要 L2 实名认证')
    router.push({ name: 'authCenter', query: { from: '/post/publish' } })
    return
  }
  router.push('/post/publish')
}

/**
 * 打招呼：优先走 POST /sessions（后端会复用已有单聊会话），
 * 这样置顶、免打扰、清空记录等本地设置在消息列表里是同一条会话；
 * 接口不通再退回本地会话，保证按钮不会点了没反应。
 */
async function goChat() {
  if (homepage.value?.friend === false) {
    showToast('未加搭子，请从 TA 的闲置点「聊一聊」发起沟通')
    return
  }
  const peerId = homepage.value?.userId || viewedUserId.value
  if (!peerId) return
  if (chatLoading.value) return
  chatLoading.value = true
  try {
    const result = await createSession({ targetId: String(peerId) })
    const sessionId = result?.sessionId || result?.id
    if (sessionId) {
      router.push(`/chat/${sessionId}`)
      return
    }
    throw new Error('empty session')
  } catch (e) {
    const thread = ensureLocalThread({
      userId: peerId,
      nickname: displayName.value,
      avatarUrl: homepage.value?.avatarUrl || ''
    })
    if (thread) {
      router.push(`/chat/${thread.sessionId}`)
    } else {
      showToast('暂时无法发起会话')
    }
  } finally {
    chatLoading.value = false
  }
}

async function shareHomepage() {
  const link = `${window.location.origin}${window.location.pathname}#/user/${viewedUserId.value}`
  try {
    await navigator.clipboard.writeText(link)
    showToast('主页链接已复制')
  } catch (e) {
    showToast(`复制失败，可手动复制：${link}`)
  }
}

async function onMoreSelect(action) {
  moreShow.value = false
  if (action.value === 'share') {
    await shareHomepage()
    return
  }
  if (action.value === 'report') {
    reportShow.value = true
    return
  }
  if (action.value === 'block') {
    try {
      await showConfirmDialog({
        title: '屏蔽该用户',
        message: '屏蔽后不再接收对方消息，也不会再看到对方动态。',
        confirmButtonText: '屏蔽'
      })
    } catch (e) {
      return
    }
    try {
      await addBlacklist(viewedUserId.value)
      showToast('已屏蔽')
      router.back()
    } catch (e) {
      showToast(e.message || '屏蔽失败')
    }
  }
}

onMounted(load)

watch(
  () => route.params.id,
  (id, oldId) => {
    if (String(id) !== String(oldId)) {
      homepage.value = null
      load()
    }
  }
)
</script>

<style scoped>
.homepage {
  padding-bottom: 24px;
}

.homepage__edit-link {
  font-size: 12px;
  color: var(--mida-primary-deep);
}

.homepage__more {
  font-size: 19px;
  color: var(--mida-text);
}

.homepage__hero-wrap {
  padding-top: 14px;
}

.homepage__hero {
  position: relative;
  overflow: hidden;
  padding: 20px 18px 16px;
  border-radius: 20px;
  color: #fff;
  box-shadow: 0 14px 32px rgba(244, 81, 30, 0.18);
}

.homepage__orb {
  position: absolute;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  pointer-events: none;
}

.homepage__orb--one {
  width: 120px;
  height: 120px;
  right: -26px;
  top: -52px;
}

.homepage__orb--two {
  width: 52px;
  height: 52px;
  right: 70px;
  bottom: 62px;
  background: rgba(255, 255, 255, 0.12);
}

.homepage__identity {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: flex-start;
  gap: 13px;
}

.homepage__avatar {
  box-shadow: 0 0 0 4px rgba(255, 255, 255, 0.42);
}

.homepage__identity-main {
  flex: 1;
  min-width: 0;
  padding-top: 2px;
}

.homepage__name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.homepage__name-row strong {
  font-size: 20px;
  letter-spacing: 0.2px;
}

/* 等级标签在彩色封面上要换成半透明白，否则橙底橙字看不清 */
.homepage__name-row :deep(.van-tag) {
  border-color: rgba(255, 255, 255, 0.4);
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
}

.homepage__school {
  padding: 1px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.22);
  font-size: 11.5px;
}

.homepage__signature {
  margin: 7px 0 0;
  font-size: 12.5px;
  line-height: 1.6;
  opacity: 0.88;
  word-break: break-word;
}

.homepage__hero-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.homepage__hero-tags span {
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.16);
  font-size: 11px;
}

.homepage__stats {
  position: relative;
  z-index: 1;
  display: flex;
  margin-top: 18px;
  padding-top: 12px;
  border-top: 1px solid rgba(255, 255, 255, 0.26);
}

.homepage__stat {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding: 0;
  border: none;
  background: transparent;
  color: inherit;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
}

.homepage__stat strong {
  font-size: 18px;
  line-height: 1.2;
}

.homepage__stat span {
  font-size: 11px;
  opacity: 0.76;
}

.homepage__actions {
  position: relative;
  z-index: 1;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 14px;
}

.homepage__actions :deep(.van-button) {
  min-width: 88px;
}

.homepage__actions :deep(.van-button--default) {
  background: rgba(255, 255, 255, 0.92);
  border-color: transparent;
  color: #626a75;
}

.homepage__body {
  padding-top: 12px;
}

.homepage__main {
  min-width: 0;
}

.homepage__tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  overflow-x: auto;
}

.homepage__tabs button {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 7px 14px;
  border: 1px solid rgba(31, 35, 41, 0.07);
  border-radius: 999px;
  background: #fff;
  color: #4e5969;
  font-size: 13px;
  font-family: inherit;
  white-space: nowrap;
  cursor: pointer;
}

.homepage__tabs button.is-active {
  border-color: transparent;
  background: linear-gradient(135deg, #ff8a5c, #f4511e);
  color: #fff;
}

.homepage__tabs span {
  font-size: 11px;
  opacity: 0.72;
}

.homepage__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.homepage__grid .homepage__empty {
  grid-column: 1 / -1;
}

.homepage__goods {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.homepage__goods-card {
  position: relative;
  display: flex;
  gap: 12px;
  padding: 10px;
  cursor: pointer;
}

.homepage__goods-cover {
  flex: none;
  width: 88px;
  height: 88px;
  border-radius: 10px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f2f3f5;
  color: #c2c7ce;
  font-size: 28px;
}

.homepage__goods-cover :deep(.van-image) {
  width: 100%;
  height: 100%;
}

.homepage__goods-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.homepage__goods-main strong {
  font-size: 14px;
  line-height: 1.4;
}

.homepage__goods-price {
  margin-top: auto;
  color: var(--mida-primary-deep);
  font-size: 18px;
  font-weight: 700;
}

.homepage__goods-sold {
  position: absolute;
  right: 10px;
  top: 10px;
}

.homepage__empty {
  text-align: center;
}

.homepage__about {
  padding: 14px 16px 16px;
}

.homepage__about-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 14px;
  margin-top: 10px;
}

.homepage__about-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 9px 12px;
  border-radius: 10px;
  background: #f7f8fa;
}

.homepage__about-item span {
  font-size: 11.5px;
  color: var(--mida-text-weak);
}

.homepage__about-item strong {
  font-size: 14px;
}

.homepage__about-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
  font-size: 12px;
}

.homepage__about-tip {
  margin: 10px 0 0;
  font-size: 11.5px;
  line-height: 1.6;
}

.homepage__side {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
}

.homepage__side-card {
  padding: 14px 16px;
}

.homepage__side-title {
  font-size: 13.5px;
  font-weight: 600;
  margin-bottom: 10px;
}

.homepage__side-stats {
  display: flex;
  gap: 8px;
}

.homepage__side-stats > div {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
  padding: 8px 0;
  border-radius: 10px;
  background: #fff6f0;
}

.homepage__side-stats strong {
  font-size: 16px;
  color: var(--mida-primary-deep);
}

.homepage__side-stats span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.homepage__side-tip {
  margin: 10px 0 0;
  font-size: 11.5px;
  line-height: 1.6;
}

.homepage__recent {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.homepage__recent-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: none;
  border-radius: 10px;
  background: #f7f8fa;
  color: var(--mida-text);
  font-size: 12.5px;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
}

.homepage__recent-row span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.homepage__side-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.homepage-editor {
  padding: 16px 18px calc(16px + env(safe-area-inset-bottom));
}

.homepage-editor__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16px;
}

.homepage-editor__head strong {
  font-size: 17px;
}

.homepage-editor__head .van-icon {
  font-size: 18px;
  color: #86909c;
  cursor: pointer;
}

.homepage-editor__field {
  margin-bottom: 16px;
}

.homepage-editor__field > label {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-bottom: 7px;
  font-size: 13px;
  font-weight: 600;
}

.homepage-editor__field > label em {
  font-size: 11px;
  font-style: normal;
  font-weight: 400;
}

.homepage-editor__field :deep(.van-cell) {
  padding: 8px 10px;
  border-radius: 10px;
  background: #f5f6f8;
}

.homepage-editor__field :deep(.van-field__control) {
  font-size: 13px;
}

.homepage-editor__themes {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.homepage-editor__themes button {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 12px;
  border: 2px solid transparent;
  border-radius: 10px;
  color: #fff;
  font-size: 12px;
  font-family: inherit;
  cursor: pointer;
}

.homepage-editor__themes button.is-active {
  border-color: #1f2329;
}

.homepage-editor__orders {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.homepage-editor__orders button {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
  padding: 11px 12px;
  border: 1px solid var(--mida-border);
  border-radius: 10px;
  background: #fff;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
}

.homepage-editor__orders button strong {
  font-size: 13px;
}

.homepage-editor__orders button span {
  font-size: 11px;
  color: var(--mida-text-weak);
}

.homepage-editor__orders button.is-active {
  border-color: var(--mida-primary);
  background: #fff6f0;
}

.homepage-editor__foot {
  margin-top: 8px;
}

@media (max-width: 420px) {
  .homepage__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .homepage__about-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

/* 桌面端：主栏 + 右栏，信息密度更接近 QQ 资料卡 */
@media (min-width: 1024px) {
  .homepage__body {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 300px;
    gap: 18px;
    align-items: start;
  }

  .homepage__side {
    position: sticky;
    top: 78px;
    margin-top: 0;
  }

  /* auto-fit：只有 1 条动态时卡片铺满主栏，2 条时平分，不会留一个空格子 */
  .homepage__grid {
    grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  }

  /* 桌面封面改成「左身份 / 右数据与操作」，避免右侧大片留白 */
  .homepage__hero {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 440px;
    grid-template-areas:
      'id stats'
      'id actions';
    align-items: center;
    column-gap: 28px;
    padding: 26px 26px 20px;
  }

  .homepage__identity {
    grid-area: id;
  }

  .homepage__stats {
    grid-area: stats;
    margin-top: 0;
    padding-top: 0;
    padding-left: 24px;
    border-top: none;
    border-left: 1px solid rgba(255, 255, 255, 0.26);
  }

  .homepage__actions {
    grid-area: actions;
    justify-content: flex-end;
    margin-top: 14px;
  }

  .homepage__about-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
