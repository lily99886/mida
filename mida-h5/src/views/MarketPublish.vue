<template>
  <div class="page market-publish">
    <van-nav-bar :title="editing ? '修改闲置' : '发布闲置'" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="publish__grid">
      <div class="publish__form">
        <div v-if="rejectReason" class="section">
          <div class="card publish-reject">
            <div class="publish-reject__title"><van-icon name="warning-o" /> 上次提交被驳回</div>
            <p class="publish-reject__reason">{{ rejectReason }}</p>
            <p class="muted">按驳回原因修改后重新提交，提交后状态回到「待审批」。</p>
          </div>
        </div>
        <div class="section">
          <div class="card">
            <van-field v-model="form.title" label="标题" maxlength="50" placeholder="例如：九成新山地自行车，送车锁" />
            <van-field v-model="form.price" label="售价" type="number" placeholder="0.00">
              <template #button><span class="muted">元</span></template>
            </van-field>
            <van-field v-model="form.originalPrice" label="原价" type="number" placeholder="可不填">
              <template #button><span class="muted">元</span></template>
            </van-field>
            <van-field
              v-model="cityLabel"
              label="交易城市"
              readonly
              is-link
              placeholder="选择城市"
              @click="cityPicker = true"
            />
          </div>
        </div>

        <div class="section">
          <div class="card">
            <div class="publish-row">
              <div class="publish-label">分类</div>
              <div class="publish-chips">
                <van-tag
                  v-for="item in categories"
                  :key="item"
                  :type="form.category === item ? 'primary' : 'default'"
                  size="medium"
                  class="publish-chip"
                  @click="form.category = item"
                >
                  {{ item }}
                </van-tag>
              </div>
            </div>
            <div class="publish-row">
              <div class="publish-label">成色</div>
              <div class="publish-chips">
                <van-tag
                  v-for="item in conditions"
                  :key="item"
                  :type="form.condition === item ? 'primary' : 'default'"
                  size="medium"
                  class="publish-chip"
                  @click="form.condition = item"
                >
                  {{ item }}
                </van-tag>
              </div>
            </div>
          </div>
        </div>

        <div class="section">
          <div class="card">
            <van-field
              v-model="form.description"
              label="详细说明"
              type="textarea"
              rows="4"
              maxlength="800"
              show-word-limit
              placeholder="入手时间、瑕疵、配件、面交地点，写清楚更好卖"
            />
            <van-field v-model="form.imageUrl" label="图片地址" placeholder="可选，填 http(s) 图片链接" />
            <p class="muted publish-tip">
              暂时没有接图片上传，先支持图片链接；不填会用分类占位图。
            </p>
          </div>
        </div>
      </div>

      <aside class="publish__aside">
        <div class="card publish-preview">
          <div class="card__title">发布后效果</div>
          <div class="preview-row">
            <div
              class="preview-cover"
              :style="{ background: theme.background, color: theme.color }"
            >
              <img v-if="form.imageUrl" :src="form.imageUrl" alt="预览图" />
              <van-icon v-else :name="theme.icon" />
            </div>
            <div class="preview-info">
              <div class="preview-title">{{ form.title || '你的闲置标题' }}</div>
              <div class="preview-price">¥{{ form.price || '0.00' }}</div>
              <div class="muted">{{ form.condition }} · {{ cityLabel || '同城' }}</div>
            </div>
          </div>
          <ul class="preview-checklist">
            <li :class="{ 'is-done': form.title.trim().length >= 2 }">标题写清楚品牌 / 型号</li>
            <li :class="{ 'is-done': Number(form.price) > 0 }">售价与成色保持一致</li>
            <li :class="{ 'is-done': Boolean(form.description.trim()) }">补充瑕疵与面交地点</li>
          </ul>
        </div>

        <div class="card publish__aside-submit">
          <van-button type="primary" block round :loading="submitting" @click="onSubmit">
            {{ editing ? '重新提交审核' : '提交发布，等待审核' }}
          </van-button>
          <p class="muted publish-foot">
            提交后进入待审批，管理员通过前不会对外展示，也不能被下单。
          </p>
        </div>
      </aside>
    </div>

    <div class="bottom-bar mobile-only">
      <van-button type="primary" block round :loading="submitting" @click="onSubmit">
        {{ editing ? '重新提交审核' : '提交发布，等待审核' }}
      </van-button>
      <p class="muted publish-foot">审批通过后才对外展示；发布免费，买家付款由平台托管。</p>
    </div>

    <CityPicker v-model:show="cityPicker" :value="form.cityCode" @select="onSelectCity" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import CityPicker from '@/components/CityPicker.vue'
import { createSecondhandItem, getSecondhandItem, updateSecondhandItemContent } from '@/api/secondhand'
import { SECONDHAND_CATEGORIES, SECONDHAND_CONDITIONS, categoryTheme } from '@/constants/secondhand'
import { cityNameOf } from '@/constants/regions'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const editing = ref(false)
const rejectReason = ref('')
const editId = computed(() => (route.query.edit ? String(route.query.edit) : ''))
const categories = SECONDHAND_CATEGORIES
const conditions = SECONDHAND_CONDITIONS
const submitting = ref(false)
const cityPicker = ref(false)
const form = reactive({
  title: '',
  price: '',
  originalPrice: '',
  category: '教材',
  condition: '九成新',
  cityCode: '513401',
  description: '',
  imageUrl: ''
})

const cityLabel = computed({
  get: () => (form.cityCode ? cityNameOf(form.cityCode) : ''),
  set: () => {}
})
const theme = computed(() => categoryTheme(form.category))

onMounted(loadEditing)

function onSelectCity({ code }) {
  form.cityCode = code
}

function validate() {
  if (form.title.trim().length < 2) return '标题至少 2 个字'
  if (Number(form.price) <= 0) return '售价要大于 0'
  if (form.originalPrice && Number(form.originalPrice) < Number(form.price)) return '原价不能低于售价'
  if (!form.cityCode) return '选一下交易城市'
  return ''
}

async function loadEditing() {
  if (!editId.value) return
  try {
    const { item } = await getSecondhandItem(editId.value)
    if (!item) return
    if (String(item.sellerId) !== String(userStore.userId)) {
      showToast('只能修改自己发布的闲置')
      router.replace('/market')
      return
    }
    if (Number(item.auditStatus) === 1) {
      showToast('已通过审核的闲置不支持直接修改，请下架后重新发布')
      router.replace('/market/orders?tab=items')
      return
    }
    editing.value = true
    rejectReason.value = item.rejectReason || ''
    Object.assign(form, {
      title: item.title || '',
      price: item.price === null || item.price === undefined ? '' : String(item.price),
      originalPrice: item.originalPrice ? String(item.originalPrice) : '',
      category: item.category || '教材',
      condition: item.condition || '九成新',
      cityCode: item.cityCode || '513401',
      description: item.description || '',
      imageUrl: item.imageUrl || ''
    })
  } catch (e) {
    showToast(e.message || '加载失败')
  }
}

async function onSubmit() {
  const message = validate()
  if (message) {
    showToast(message)
    return
  }
  submitting.value = true
  try {
    const payload = {
      title: form.title.trim(),
      price: Number(form.price),
      originalPrice: Number(form.originalPrice || 0),
      category: form.category,
      condition: form.condition,
      cityCode: form.cityCode,
      description: form.description.trim(),
      imageUrl: form.imageUrl.trim()
    }
    if (editing.value) {
      await updateSecondhandItemContent(editId.value, payload)
      showSuccessToast('已重新提交，等待审核')
      router.replace('/market/orders?tab=items')
      return
    }
    const result = await createSecondhandItem(payload)
    // 发布已成功，取不到 id 也别把页面崩成「Cannot read properties of undefined」
    const itemId = result?.itemId || result?.item?.itemId
    showSuccessToast('已提交，等待管理员审核')
    if (!itemId) {
      router.replace('/market/orders?tab=items')
      return
    }
    router.replace('/market/orders?tab=items')
  } catch (e) {
    // 1003 = 认证等级不足：多半是刚实名通过但本地等级还没刷新，别只弹一个错字
    if (e?.code === 1003) {
      await userStore.fetchProfile(true).catch(() => {})
      showToast('发布闲置需要 L2 实名认证，去认证中心完成实名')
      router.push({ name: 'authCenter', query: { from: '/market/publish' } })
      return
    }
    showToast(e.message || '发布失败')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.publish-reject {
  border: 1px solid #ffd8bf;
  background: #fff7f0;
}

.publish-reject__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: #d4380d;
}

.publish-reject__reason {
  margin: 8px 0 6px;
  color: #873800;
  line-height: 1.6;
}

.card__title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 12px;
}

.publish-row {
  padding: 10px 0;
}

.publish-row + .publish-row {
  border-top: 1px solid var(--mida-border);
}

.publish-label {
  font-size: 14px;
  margin-bottom: 8px;
}

.publish-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.publish-chip {
  padding: 4px 10px;
}

.publish-tip {
  margin: 6px 0 0;
  line-height: 1.6;
}

.publish-preview {
  background: #fffaf6;
}

.preview-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.preview-cover {
  flex: none;
  width: 72px;
  height: 72px;
  border-radius: 10px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 30px;
}

.preview-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.preview-checklist {
  margin: 14px 0 0;
  padding: 12px 0 0;
  border-top: 1px dashed rgba(255, 122, 69, 0.28);
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.preview-checklist li {
  position: relative;
  padding-left: 20px;
  font-size: 12px;
  color: var(--mida-text-weak);
}

.preview-checklist li::before {
  content: '○';
  position: absolute;
  left: 0;
  color: #d5d9df;
}

.preview-checklist li.is-done {
  color: #0f9f6e;
}

.preview-checklist li.is-done::before {
  content: '✓';
  color: #0f9f6e;
}

.publish__aside-submit {
  display: none;
  margin-top: 12px;
}

.publish__aside-submit .van-button {
  height: 44px;
  border: none;
}

@media (min-width: 1024px) {
  .publish__grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 320px;
    gap: 18px;
    align-items: start;
    padding: 8px 28px 48px;
  }

  .publish__form .section {
    padding: 12px 0;
  }

  .publish__aside {
    position: sticky;
    top: 78px;
    padding-top: 12px;
  }

  .publish__aside-submit {
    display: block;
  }

  .bottom-bar.mobile-only {
    display: none !important;
  }
}

.preview-info {
  min-width: 0;
}

.preview-title {
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-price {
  margin: 4px 0;
  color: #e8590c;
  font-size: 17px;
  font-weight: 600;
}

.publish-foot {
  margin: 8px 0 0;
  text-align: center;
}
</style>
