<template>
  <div class="page auth-page">
    <van-nav-bar title="认证中心" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="section">
      <div class="card profile">
        <div class="profile__main">
          <UserAvatar :src="profile?.avatarUrl || ''" :name="profile?.nickname || '觅'" :size="48" />
          <div class="profile__info">
            <div class="profile__name">
              <span>{{ profile?.nickname || '未登录' }}</span>
              <van-icon name="edit" class="profile__edit" @click="router.push('/profile/edit')" />
            </div>
            <van-tag type="primary" plain>{{ levelText }}</van-tag>
          </div>
        </div>
        <div class="profile__benefits">
          <div v-if="benefitItems.length === 0" class="muted">暂无生效权益</div>
          <van-tag v-for="item in benefitItems" :key="item.key" type="warning" plain class="profile__benefit">
            {{ item.key }}：{{ item.value }}
          </van-tag>
        </div>
      </div>
    </div>

    <!-- 实名认证（L2）：通过后这里直接显示「已实名成功」，旁边给「更改实名」入口 -->
    <div class="section">
      <div class="card">
        <div class="card__head">
          <span class="card__title">实名认证</span>
          <div class="card__head-actions">
            <van-tag v-if="identity.verified && !identity.pendingChange" type="success" plain>已实名成功</van-tag>
            <van-tag v-if="identity.pendingChange" type="warning" plain>审批中</van-tag>
            <van-tag v-if="Number(identity.auditStatus) === 2" type="danger" plain>已驳回</van-tag>
            <van-tag v-if="!identity.verified && !identity.pendingChange && Number(identity.auditStatus) !== 2" plain>
              未认证
            </van-tag>
            <span
              v-if="identity.verified && !editing"
              class="auth-page__link"
              :class="{ 'auth-page__link--disabled': identity.pendingChange }"
              @click="onStartEdit"
            >
              更改实名
            </span>
          </div>
        </div>

        <template v-if="identity.verified && !editing">
          <van-cell title="姓名" :value="identity.realNameMask || '—'" />
          <van-cell title="证件号" :value="identity.idCardMask || '—'" />
          <van-cell title="认证时间" :value="formatTime(identity.verifiedAt) || '—'" />
          <van-cell title="结论有效期" :value="identity.expireAt ? formatTime(identity.expireAt) : '长期有效'" />

          <div v-if="identity.pendingChange" class="auth-page__notice auth-page__notice--pending">
            <van-icon name="clock-o" />
            <span>
              新的实名信息已提交（{{ formatTime(identity.auditTime) || '刚刚' }}），正在人工审批。
              审批通过前仍按原实名信息享受权益，期间不能重复提交。
            </span>
          </div>
          <div v-else-if="Number(identity.auditStatus) === 2" class="auth-page__notice auth-page__notice--reject">
            <van-icon name="warning-o" />
            <span>
              上次实名变更被驳回{{ identity.auditTime ? `（${formatTime(identity.auditTime)}）` : '' }}：
              {{ identity.rejectReason || '未填写原因' }}。原实名信息继续有效，可按原因修改后重新提交。
            </span>
          </div>
          <div v-else class="auth-page__notice auth-page__notice--ok">
            <van-icon name="passed" />
            <span>实名已通过，可以发布闲置、下单交易。要更换实名请点右上角「更改实名」。</span>
          </div>
          <p class="muted">
            为保障账号安全，实名信息不支持直接修改：提交新信息后进入人工审核，
            审核通过才生效，审核期间原认证继续有效，通过后只保留一条实名记录。
          </p>
        </template>

        <template v-else>
          <div v-if="Number(identity.auditStatus) === 2" class="auth-page__notice auth-page__notice--reject">
            <van-icon name="warning-o" />
            <span>
              上次提交被驳回{{ identity.auditTime ? `（${formatTime(identity.auditTime)}）` : '' }}：
              {{ identity.rejectReason || '未填写原因' }}。按原因修正后重新提交，提交后回到「审批中」，
              旧驳回原因会被清除。
            </span>
          </div>
          <div v-if="editing" class="auth-page__notice auth-page__notice--warn">
            <van-icon name="warning-o" />
            <span>
              正在修改实名信息：提交后需要人工审核，审核期间原认证继续有效，
              通过后按新信息展示。
            </span>
          </div>
          <van-field
            v-model="realNameForm.realName"
            label="姓名"
            maxlength="10"
            placeholder="与身份证一致，2-10 个汉字"
          />
          <van-field
            v-model="realNameForm.idCard"
            label="身份证号"
            maxlength="18"
            placeholder="18 位身份证号"
          />
          <p class="muted auth-page__hint">姓名只支持汉字，不能包含字母、数字或符号。</p>

          <div class="auth-page__submit">
            <van-button type="primary" block round :loading="submitting" @click="onSubmitRealName">
              {{ editing ? '提交变更，等待审核' : '提交实名认证' }}
            </van-button>
          </div>
          <div v-if="editing" class="auth-page__cancel" @click="cancelEdit">取消修改</div>
          <p class="muted">提交后仅保存材料摘要与脱敏信息，不上传证件原件。</p>
        </template>
      </div>
    </div>

    <!-- 学生认证（L3） -->
    <div class="section">
      <div class="card">
        <div class="card__head">
          <span class="card__title">学生认证</span>
          <van-tag v-if="schoolPassed" type="success" plain>已认证</van-tag>
          <van-tag v-else-if="schoolPending" type="warning" plain>审批中</van-tag>
          <van-tag v-else-if="schoolRejected" type="danger" plain>已驳回</van-tag>
          <van-tag v-else plain>未认证</van-tag>
        </div>

        <template v-if="schoolPassed">
          <van-cell title="学籍报告编号" :value="schoolRecord.reportNo || '—'" />
          <van-cell title="认证时间" :value="formatTime(schoolRecord.createTime) || '—'" />
          <van-cell title="结论有效期" :value="schoolRecord.expireAt ? formatTime(schoolRecord.expireAt) : '长期有效'" />
          <p class="muted">学籍信息与报告编号一一绑定，不支持自行修改，如有误请在安全中心提交申诉。</p>
        </template>

        <template v-else>
          <div v-if="schoolPending" class="auth-page__notice auth-page__notice--pending">
            <van-icon name="clock-o" />
            <span>学籍报告已提交，等待人工审批，通过后自动升级为 L3。</span>
          </div>
          <div v-else-if="schoolRejected" class="auth-page__notice auth-page__notice--reject">
            <van-icon name="warning-o" />
            <span>
              上次学生认证被驳回{{ schoolLatest?.auditTime ? `（${formatTime(schoolLatest.auditTime)}）` : '' }}：
              {{ schoolLatest?.rejectReason || '未填写原因' }}。修正报告编号后可重新提交。
            </span>
          </div>
          <van-field
            v-model="schoolForm.reportNo"
            label="学籍报告编号"
            maxlength="64"
            placeholder="学信网学籍报告编号，全局唯一"
          />
          <div class="auth-page__submit">
            <van-button type="primary" block round :loading="submitting" @click="onSubmitSchool">
              提交学生认证
            </van-button>
          </div>
          <p class="muted">L3 走人工审核，报告编号全局唯一，不能与他人重复。</p>
        </template>
      </div>
    </div>

    <!-- 认证记录：提交过什么、结论如何，一直保留 -->
    <div class="section">
      <div class="card">
        <div class="card__head">
          <span class="card__title">认证记录</span>
          <span class="muted">{{ records.length }} 条</span>
        </div>
        <div v-if="!records.length" class="muted auth-page__empty">暂无认证记录，提交认证后会在这里留痕。</div>
        <div v-for="item in records" :key="item.recordId" class="auth-page__record">
          <div class="auth-page__record-head">
            <span class="auth-page__record-title">{{ typeText(item.authType) }}</span>
            <van-tag :type="resultTagType(item.verifyResult)" plain>
              {{ resultText(item.verifyResult) }}
            </van-tag>
          </div>
          <div class="muted auth-page__record-line">{{ formatTime(item.createTime) }} · 记录号 {{ item.recordId }}</div>
          <div v-if="item.realNameMask || item.idCardMask" class="muted auth-page__record-line">
            {{ item.realNameMask || '—' }} · {{ item.idCardMask || '—' }}
          </div>
          <div v-if="item.reportNo" class="muted auth-page__record-line">学籍报告 {{ item.reportNo }}</div>
          <div v-if="item.auditTime" class="muted auth-page__record-line">审批时间 {{ formatTime(item.auditTime) }}</div>
          <div v-if="item.rejectReason" class="auth-page__record-reject">
            驳回原因：{{ item.rejectReason }}
          </div>
        </div>
        <div v-if="hasMore" class="auth-page__refresh">
          <van-button size="small" plain type="primary" :loading="loadingMore" @click="loadMore">查看更多</van-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import UserAvatar from '@/components/UserAvatar.vue'
import { getIdentityStatus, listVerifications, submitVerification } from '@/api/auth'
import { useUserStore } from '@/stores/user'
import { isValidIdCard, isValidRealName } from '@/utils/identity'
import { AUTH_LEVEL, label as enumLabel } from '@/constants/enums'

const router = useRouter()
const userStore = useUserStore()

const submitting = ref(false)
const loadingMore = ref(false)
const editing = ref(false)
const realNameForm = reactive({ realName: '', idCard: '' })
const schoolForm = reactive({ reportNo: '' })
const identity = ref({})
const records = ref([])
const nextCursor = ref(null)
const hasMore = ref(false)

const profile = computed(() => userStore.profile)
const levelText = computed(() => enumLabel(AUTH_LEVEL, userStore.authLevel))
const benefitItems = computed(() => {
  const benefits = profile.value?.benefits || {}
  return Object.entries(benefits).map(([key, value]) => ({ key, value }))
})
const schoolRecord = computed(
  () => records.value.find((item) => Number(item.authType) === 2 && Number(item.verifyResult) === 1) || null
)
const schoolPassed = computed(() => Boolean(schoolRecord.value))
const schoolPending = computed(() =>
  records.value.some((item) => Number(item.authType) === 2 && Number(item.verifyResult) === 3)
)
// 最近一条学生认证记录：用于展示驳回原因与审批时间
const schoolLatest = computed(() => records.value.find((item) => Number(item.authType) === 2) || null)
const schoolRejected = computed(() =>
  Boolean(schoolLatest.value)
  && Number(schoolLatest.value.verifyResult) === 2
  && !schoolPassed.value
  && !schoolPending.value
)

function formatTime(value) {
  if (!value) return ''
  const raw = String(value)
  if (/^\d{11,}$/.test(raw)) {
    const date = new Date(Number(raw))
    if (!Number.isNaN(date.getTime())) {
      const pad = (n) => String(n).padStart(2, '0')
      return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
    }
  }
  return raw.replace('T', ' ').slice(0, 16)
}

function typeText(authType) {
  return Number(authType) === 1 ? '实名认证 → L2' : '学生认证 → L3'
}

function resultText(result) {
  const map = { 1: '已通过', 2: '未通过', 3: '待人工审核' }
  return map[Number(result)] || '—'
}

function resultTagType(result) {
  const map = { 1: 'success', 2: 'danger', 3: 'warning' }
  return map[Number(result)] || 'default'
}

async function sha256(text) {
  if (window.crypto?.subtle) {
    const buffer = await window.crypto.subtle.digest('SHA-256', new TextEncoder().encode(text))
    return Array.from(new Uint8Array(buffer))
      .map((byte) => byte.toString(16).padStart(2, '0'))
      .join('')
  }
  let seed = 0
  for (let i = 0; i < text.length; i += 1) seed = (seed * 31 + text.charCodeAt(i)) >>> 0
  return Array.from({ length: 8 }, () => seed.toString(16).padStart(8, '0')).join('')
}

function validateRealName() {
  const name = realNameForm.realName.trim()
  if (!name) {
    showToast('请填写姓名')
    return false
  }
  if (!isValidRealName(name)) {
    showToast('姓名需为 2-10 个汉字，不能包含字母或数字')
    return false
  }
  if (!isValidIdCard(realNameForm.idCard)) {
    showToast('身份证号格式不正确')
    return false
  }
  return true
}

async function loadRecords(cursor) {
  const page = await listVerifications({ cursor, size: 10 })
  const list = page?.list || []
  records.value = cursor ? [...records.value, ...list] : list
  nextCursor.value = page?.nextCursor || null
  hasMore.value = Boolean(page?.hasMore)
}

async function load() {
  try {
    await loadRecords()
  } catch (e) {
    records.value = []
  }
  try {
    identity.value = (await getIdentityStatus()) || {}
  } catch (e) {
    // 老数据没有脱敏字段时退化为"已认证但没有可展示要素"，不让页面空白
    identity.value = { verified: records.value.some((item) => Number(item.authType) === 1 && Number(item.verifyResult) === 1) }
  }
}

async function loadMore() {
  if (!nextCursor.value || loadingMore.value) return
  loadingMore.value = true
  try {
    await loadRecords(nextCursor.value)
  } catch (e) {
    showToast(e.message)
  } finally {
    loadingMore.value = false
  }
}

function onStartEdit() {
  // 变更还在人工审核时不允许再提一次，否则会叠出多条待审记录
  if (identity.value.pendingChange) {
    showToast('实名变更审核中，通过后才能再次更改')
    return
  }
  editing.value = true
  realNameForm.realName = ''
  realNameForm.idCard = ''
}

function cancelEdit() {
  editing.value = false
  realNameForm.realName = ''
  realNameForm.idCard = ''
}

async function onSubmitRealName() {
  if (!validateRealName()) return
  submitting.value = true
  try {
    const payload = {
      authType: 1,
      realName: realNameForm.realName.trim(),
      idCard: realNameForm.idCard.toUpperCase(),
      materialDigest: await sha256(`${realNameForm.realName}${realNameForm.idCard}`)
    }
    await submitVerification(payload)
    const wasEditing = editing.value
    editing.value = false
    realNameForm.realName = ''
    realNameForm.idCard = ''
    await load()
    await userStore.fetchProfile(true)
    if (wasEditing && identity.value.pendingChange) {
      showSuccessToast('变更已提交，等待人工审批')
    } else {
      showSuccessToast('已提交，等待人工审批')
    }
  } catch (e) {
    showToast(e.message)
  } finally {
    submitting.value = false
  }
}

async function onSubmitSchool() {
  const reportNo = schoolForm.reportNo.trim()
  if (!reportNo) {
    showToast('请填写学籍报告编号')
    return
  }
  submitting.value = true
  try {
    await submitVerification({
      authType: 2,
      reportNo,
      materialDigest: await sha256(reportNo)
    })
    schoolForm.reportNo = ''
    await load()
    await userStore.fetchProfile(true)
    showSuccessToast('已提交，等待人工审批')
  } catch (e) {
    showToast(e.message)
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  userStore.fetchProfile().catch(() => {})
  load()
})
</script>

<style scoped>
.profile__main {
  display: flex;
  align-items: center;
  gap: 12px;
}

.profile__name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 4px;
}

.profile__edit {
  color: var(--mida-primary);
  font-size: 16px;
  padding: 2px;
}

.profile__benefits {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 12px;
}

.profile__benefit {
  margin: 0;
}

.card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
}

.card__head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.auth-page__link {
  font-size: 13px;
  color: var(--mida-primary);
}

.auth-page__link--disabled {
  color: #c9cdd4;
}

.card__title {
  font-size: 15px;
  font-weight: 600;
}

.auth-page__submit {
  padding: 14px 0 4px;
}

.auth-page__cancel {
  padding-top: 10px;
  text-align: center;
  font-size: 13px;
  color: var(--mida-text-weak);
}

.auth-page__refresh {
  padding-top: 10px;
  text-align: center;
}

.auth-page__hint {
  margin: 6px 0 0;
}

.auth-page__notice {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 10px 12px;
  margin: 8px 0;
  border-radius: 10px;
  font-size: 12px;
  line-height: 1.6;
}

.auth-page__notice--warn {
  background: #fff7e8;
  color: #b25e00;
}

.auth-page__notice--pending {
  background: #fffbe6;
  color: #ad6800;
}

.auth-page__notice--reject {
  background: #fff1f0;
  color: #cf1322;
  border: 1px solid #ffccc7;
}

.auth-page__record-reject {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: #cf1322;
}

.auth-page__notice--ok {
  background: #eefaf1;
  color: #1f7a3d;
}

.auth-page__record {
  padding: 10px 0;
  border-bottom: 1px solid var(--mida-border);
}

.auth-page__record:last-child {
  border-bottom: 0;
}

.auth-page__record-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.auth-page__record-title {
  font-size: 14px;
  font-weight: 600;
}

.auth-page__record-line {
  margin-top: 4px;
}

.auth-page__empty {
  padding: 8px 0;
}
</style>
