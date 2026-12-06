<template>
  <div class="page profile-page">
    <van-nav-bar title="我的" fixed placeholder>
      <template #right>
        <span class="profile__auth-link" @click="router.push('/auth')">{{ levelShort }}</span>
      </template>
    </van-nav-bar>

    <div class="profile-hero-wrap">
      <div class="profile-hero">
        <span class="profile-hero__orb profile-hero__orb--one" />
        <span class="profile-hero__orb profile-hero__orb--two" />

        <div class="profile-hero__main" @click="router.push(selfHomepagePath)">
          <UserAvatar
            class="profile-hero__avatar"
            :src="profile?.avatarUrl || ''"
            :name="profile?.nickname || '觅搭'"
            :size="64"
          />
          <div class="profile-hero__info">
            <div class="profile-hero__name-row">
              <span class="profile-hero__nickname">{{ profile?.nickname || '未登录' }}</span>
              <span class="profile-hero__edit" @click.stop="goEdit">
                <van-icon name="edit" />
              </span>
            </div>
            <div class="profile-hero__tags">
              <van-tag v-if="isMember" type="warning" round>觅搭会员</van-tag>
              <van-tag type="primary" plain round>{{ levelText }}</van-tag>
              <van-tag
                v-if="profile?.creditScore"
                type="warning"
                plain
                round
                class="profile-hero__credit-tag"
                @click.stop="router.push('/credit')"
              >
                信用 {{ profile.creditScore }} ›
              </van-tag>
            </div>
            <div class="profile-hero__signature">
              {{ profile?.signature || '还没有写签名，点铅笔补一句，让搭子先认识你。' }}
            </div>
          </div>
        </div>

        <div class="profile-hero__stats">
          <div class="profile-hero__stat" @click="router.push('/auth')">
            <strong>{{ levelShort }}</strong>
            <span>认证等级</span>
          </div>
          <div class="profile-hero__stat" @click="router.push('/credit')">
            <strong>{{ creditText }}</strong>
            <span class="profile-hero__stat-label">信用分 <span class="profile-hero__stat-more">详情</span></span>
          </div>
          <div class="profile-hero__stat" @click="router.push('/membership')">
            <strong>{{ memberDaysText }}</strong>
            <span>{{ memberDaysCaption }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="profile-quick">
      <div
        v-for="action in quickActions"
        :key="action.key"
        class="profile-quick__item"
        @click="action.run()"
      >
        <span class="profile-quick__icon" :style="{ background: action.background, color: action.color }">
          <van-icon :name="action.icon" />
        </span>
        <span>{{ action.label }}</span>
      </div>
    </div>

    <div class="profile-cells">
      <van-cell-group inset>
        <van-cell title="我的主页" value="动态、闲置、签名" icon="user-o" is-link :to="selfHomepagePath" />
        <van-cell title="搭子动态" value="同城信息流" icon="notes-o" is-link to="/feed" />
        <van-cell title="二手交易" value="逛市场" icon="shop-o" is-link to="/market" />
        <van-cell title="我的二手订单" value="买到的 / 卖出的" icon="orders-o" is-link to="/market/orders?tab=buy" />
        <van-cell title="认证中心" :value="levelText" icon="shield-o" is-link to="/auth" />
        <van-cell
          title="我的申请"
          value="闲置 / 认证 / 举报审批进度"
          icon="todo-list-o"
          is-link
          to="/my/applications"
        />
        <van-cell
          title="信用分"
          :value="`${creditText} 分 · 查看详情`"
          icon="star-o"
          is-link
          to="/credit"
        />
        <van-cell title="安全中心" value="登录密码 / 支付密码 / 黑名单" icon="lock" is-link to="/security" />
        <van-cell title="我的搭子" value="已互相关注" icon="friends-o" is-link to="/friends" />
        <van-cell title="钱包与转账" value="余额、额度" icon="gold-coin-o" is-link to="/wallet" />
        <van-cell title="会员中心" :value="memberText" icon="gem-o" is-link to="/membership" />
        <van-cell title="费用分摊" value="成团后 AA" icon="balance-pay" is-link to="/split" />
        <van-cell title="增值服务" value="置顶 / 曝光" icon="upgrade" is-link to="/value-added" />
        <van-cell title="转账记录" icon="balance-list-o" is-link to="/transfers" />
        <van-cell title="我的消息" icon="chat-o" is-link to="/sessions" />
      </van-cell-group>
    </div>

    <div class="profile-cells">
      <van-cell-group inset>
        <van-cell
          title="切换账号"
          value="登录其他账号"
          icon="exchange"
          is-link
          @click="onSwitchAccount"
        />
        <van-cell title="退出登录" icon="revoke" class="profile__logout" @click="onLogout" />
      </van-cell-group>
    </div>

    <p class="profile-page__footer">觅搭 · 找搭子，从一场具体的活动开始</p>

    <TabBar />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import TabBar from '@/components/TabBar.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { useUserStore } from '@/stores/user'
import { getMembership } from '@/api/membership'
import { memberDaysLeft, memberStatusText } from '@/constants/membership'
import { AUTH_LEVEL, label as enumLabel } from '@/constants/enums'

const router = useRouter()
const userStore = useUserStore()
const membership = ref(null)

const profile = computed(() => userStore.profile)
const selfHomepagePath = computed(() => (userStore.userId ? `/user/${userStore.userId}` : '/profile'))
const levelText = computed(() => enumLabel(AUTH_LEVEL, userStore.authLevel))
const levelShort = computed(() => `L${Number(userStore.authLevel || 1)}`)
const creditText = computed(() => profile.value?.creditScore || '—')
const memberText = computed(() => memberStatusText(membership.value))
const isMember = computed(() => (
  Number(membership.value?.status) === 1 && memberDaysLeft(membership.value?.expireAt) > 0
))
const memberDaysText = computed(() => (
  isMember.value ? `${memberDaysLeft(membership.value?.expireAt)}天` : '未开通'
))
const memberDaysCaption = computed(() => (isMember.value ? '会员剩余' : '会员状态'))

const quickActions = [
  {
    key: 'publish',
    label: '发需求',
    icon: 'edit',
    background: '#fff0e8',
    color: '#f4511e',
    run: () => router.push('/publish')
  },
  {
    key: 'sell',
    label: '卖闲置',
    icon: 'shop-o',
    background: '#eaf7fb',
    color: '#0b7f9c',
    run: () => router.push('/market/publish')
  },
  {
    key: 'homepage',
    label: '我的主页',
    icon: 'user-o',
    background: '#f5efff',
    color: '#7a4bcf',
    run: () => router.push(selfHomepagePath.value)
  },
  {
    key: 'membership',
    label: '会员中心',
    icon: 'gem-o',
    background: '#fff7e6',
    color: '#b76e00',
    run: () => router.push('/membership')
  }
]

function goEdit() {
  router.push('/profile/edit')
}

async function onSwitchAccount() {
  try {
    await showConfirmDialog({
      title: '切换账号',
      message: '切换账号会退出当前账号，之后用手机号验证码登录其他账号，确定吗？'
    })
  } catch (e) {
    return
  }
  userStore.logout()
  showToast('已退出当前账号，请登录其他账号')
  router.replace('/login')
}

async function onLogout() {
  try {
    await showConfirmDialog({ title: '退出登录', message: '退出后需要重新用手机号验证码登录，确定吗？' })
  } catch (e) {
    return
  }
  userStore.logout()
  showToast('已退出登录')
  router.replace('/login')
}

onMounted(() => {
  userStore.fetchProfile(true).catch((e) => showToast(e.message))
  getMembership().then((data) => { membership.value = data }).catch(() => {})
})
</script>

<style scoped>
.profile__auth-link {
  font-size: 12px;
  color: var(--mida-primary);
}

.profile-hero-wrap {
  padding: 14px 16px 0;
}

.profile-hero {
  position: relative;
  padding: 18px;
  border-radius: 20px;
  background: linear-gradient(140deg, #fff5ee 0%, #ffe0cd 100%);
  box-shadow: 0 12px 30px rgba(244, 81, 30, 0.13);
}

.profile-hero__orb {
  position: absolute;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.4);
  pointer-events: none;
}

.profile-hero__orb--one {
  width: 96px;
  height: 96px;
  right: 10px;
  top: 10px;
}

.profile-hero__orb--two {
  width: 58px;
  height: 58px;
  right: 34px;
  bottom: 10px;
  background: rgba(255, 176, 137, 0.16);
}

.profile-hero__main {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.profile-hero__avatar {
  box-shadow: 0 0 0 4px rgba(255, 255, 255, 0.78);
}

.profile-hero__info {
  flex: 1;
  min-width: 0;
  padding-top: 2px;
}

.profile-hero__name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.profile-hero__nickname {
  font-size: 20px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.profile-hero__edit {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.72);
  color: var(--mida-primary-deep);
  font-size: 14px;
}

.profile-hero__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
}

.profile-hero__signature {
  margin-top: 9px;
  font-size: 12px;
  line-height: 1.55;
  color: #9a5a3c;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.profile-hero__stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  margin-top: 16px;
  padding: 9px 0;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.66);
}

.profile-hero__stat {
  text-align: center;
}

.profile-hero__stat + .profile-hero__stat {
  border-left: 1px solid rgba(244, 81, 30, 0.12);
}

.profile-hero__stat strong {
  display: block;
  font-size: 16px;
  line-height: 1.2;
  color: #7a3516;
}

.profile-hero__stat span {
  display: block;
  margin-top: 2px;
  font-size: 10px;
  color: #a66a4c;
}

.profile-hero__stat-more {
  display: inline;
  color: #d94f1c;
  opacity: 0.85;
}

.profile-hero__credit-tag {
  cursor: pointer;
}

.profile-quick {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 4px;
  margin: 12px 16px 0;
  padding: 10px 6px;
  border-radius: var(--mida-radius);
  background: var(--mida-card);
  border: 1px solid rgba(31, 35, 41, 0.035);
  box-shadow: var(--mida-shadow);
}

.profile-quick__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  border-radius: 10px;
  font-size: 11px;
  color: #4e5969;
}

.profile-quick__item:active {
  background: #f7f8fa;
}

.profile-quick__icon {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}

.profile-cells {
  padding: 12px 0 0;
}

.profile__logout :deep(.van-cell__title),
.profile__logout :deep(.van-cell__left-icon) {
  color: var(--mida-danger);
}

.profile-page__footer {
  margin: 22px 0 76px;
  text-align: center;
  font-size: 11px;
  color: #b0b6bf;
  letter-spacing: 0.4px;
}
</style>
