<template>
  <van-popup
    :show="show"
    position="center"
    round
    closeable
    class="user-card-popup"
    @update:show="(value) => emit('update:show', value)"
  >
    <div class="user-card">
      <div class="user-card__avatar">{{ initial }}</div>
      <div class="user-card__name">
        <span>{{ card?.nickname || '对方名片' }}</span>
        <van-tag v-if="card" size="mini" plain type="primary">L{{ card.authLevel }}</van-tag>
      </div>
      <p v-if="loading" class="muted">加载中…</p>
      <p v-else-if="error" class="user-card__error">{{ error }}</p>
      <template v-else-if="card">
        <van-cell-group inset class="user-card__cells">
          <van-cell title="学校" :value="card.schoolName || '未公开'" />
          <van-cell title="距离" :value="card.distance || '附近'" />
        </van-cell-group>
        <p class="muted user-card__tip">名片只展示脱敏信息，距离为模糊化结果。</p>
      </template>
      <div class="user-card__actions">
        <van-button size="small" plain round type="primary" @click="openHomepage">查看主页</van-button>
        <van-button
          v-if="card"
          size="small"
          round
          type="primary"
          @click="emit('swipe', userId)"
        >
          加搭子
        </van-button>
      </div>
    </div>
  </van-popup>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { getUserCard } from '@/api/auth'

const props = defineProps({
  show: { type: Boolean, default: false },
  userId: { type: String, default: '' }
})
const emit = defineEmits(['update:show', 'swipe'])

const router = useRouter()
const card = ref(null)
const loading = ref(false)
const error = ref('')

/** 名片只是脱敏摘要，想看完整主页就按 QQ 的做法直接进主页 */
function openHomepage() {
  if (!props.userId) return
  emit('update:show', false)
  router.push(`/user/${props.userId}`)
}

const initial = computed(() => (card.value?.nickname || '觅').slice(0, 1))

/**
 * 加序号守卫：快速连点"看名片"会并发两个请求，
 * 先发的成功、后发的失败时会出现"有卡片又有报错"的错乱弹窗。
 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  card.value = null
  error.value = ''
  if (!props.userId) return
  loading.value = true
  try {
    const data = await getUserCard(props.userId)
    if (seq !== loadSeq) return
    card.value = data
  } catch (e) {
    if (seq !== loadSeq) return
    // 1003 才是等级不足；1004 是"资源不存在/无权查看"，不要都翻译成认证问题
    error.value =
      e.code === 1003 ? '查看名片需要完成 L2 实名认证' : e.message || '名片加载失败，请稍后重试'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () => [props.show, props.userId],
  ([visible]) => {
    if (visible) load()
  },
  { immediate: true }
)
</script>

<style scoped>
.user-card-popup {
  width: 80%;
  max-width: 340px;
  padding: 20px 16px 16px;
}

.user-card {
  text-align: center;
}

.user-card__avatar {
  width: 56px;
  height: 56px;
  margin: 0 auto;
  border-radius: 50%;
  background: #ffe7d9;
  color: #ff7a45;
  font-size: 20px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.user-card__name {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-top: 10px;
  font-size: 16px;
  font-weight: 600;
}

.user-card__cells {
  margin-top: 14px;
  text-align: left;
}

.user-card__error {
  margin-top: 12px;
  font-size: 13px;
  color: var(--mida-danger);
}

.user-card__tip {
  margin: 10px 0 0;
  line-height: 1.6;
}

.user-card__actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-top: 16px;
}
</style>
