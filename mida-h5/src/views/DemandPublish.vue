<template>
  <div class="page publish">
    <van-nav-bar :title="isEdit ? '修改需求' : '发布需求'" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="section">
      <div class="card">
        <van-field v-model="form.title" label="标题" maxlength="60" placeholder="例如：周六下午川大打球 3 缺 2" />
        <van-field v-model="cityLabel" label="城市" readonly is-link placeholder="选择城市" @click="cityPicker = true" />

        <div class="publish__row">
          <div class="publish__label">活动类型</div>
          <div class="publish__chips">
            <van-tag
              v-for="type in types"
              :key="type"
              :type="form.activityType === type ? 'primary' : 'default'"
              size="medium"
              class="publish__chip"
              @click="onPickType(type)"
            >
              {{ type }}
            </van-tag>
          </div>
        </div>

        <van-field
          v-model="form.startTime"
          label="开始时间"
          type="datetime-local"
          placeholder="至少晚于当前 10 分钟"
        />
        <van-field v-model="form.endTime" label="结束时间" type="datetime-local" placeholder="可不填" />
        <van-field v-model="form.locationName" label="活动地点" maxlength="120" placeholder="具体到场馆/门店" />
        <van-field
          v-model="form.description"
          label="详细说明"
          type="textarea"
          rows="3"
          maxlength="1000"
          show-word-limit
          placeholder="集合方式、费用、注意事项"
        />
      </div>
    </div>

    <div class="section">
      <div class="card">
        <div class="publish__row">
          <div class="publish__label">需要人数（含自己）</div>
          <van-stepper v-model="form.needCount" :min="2" :max="20" integer />
        </div>
        <div class="publish__row">
          <div class="publish__label">报名者最低等级</div>
          <van-stepper v-model="form.authLimit" :min="1" :max="4" integer />
        </div>
        <div class="publish__row publish__row--block">
          <div class="publish__label">性别限制</div>
          <van-radio-group v-model="form.genderLimit" direction="horizontal">
            <van-radio :name="0">不限</van-radio>
            <van-radio :name="1">仅男生</van-radio>
            <van-radio :name="2">仅女生</van-radio>
          </van-radio-group>
        </div>
        <div class="publish__row publish__row--block">
          <div class="publish__label">费用方式</div>
          <van-radio-group v-model="form.feeMode" direction="horizontal">
            <van-radio :name="0">免费</van-radio>
            <van-radio :name="1">AA 均摊</van-radio>
            <van-radio :name="2">我承担</van-radio>
          </van-radio-group>
        </div>
        <div class="publish__row publish__row--block">
          <div class="publish__label">参与方式</div>
          <van-radio-group v-model="form.joinMode" direction="horizontal">
            <van-radio :name="2">直接参与（先到先得）</van-radio>
            <van-radio :name="1">报名审核</van-radio>
          </van-radio-group>
          <p class="muted publish__hint">
            {{
              Number(form.joinMode) === 2
                ? '参与即占名额，满员自动成团，适合拼单/团购'
                : '报名后由你逐个通过，适合约球、约饭等要先看人的场景'
            }}
          </p>
        </div>
      </div>
    </div>

    <div class="bottom-bar">
      <van-button type="primary" block round :loading="submitting" @click="onSubmit">
        {{ isEdit ? '保存修改' : '提交审核' }}
      </van-button>
      <p class="muted publish__tip">
        {{ isEdit ? '修改后立即生效；已成团的需求不能再改，避免影响已报名的搭子。' : '发布后统一进入人工审核，审核期间仅自己可见；通过后展示在广场。' }}
      </p>
    </div>

    <CityPicker v-model:show="cityPicker" :value="form.cityCode" @select="onSelectCity" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import CityPicker from '@/components/CityPicker.vue'
import { createDemand, getDemand, updateDemand } from '@/api/demand'
import { ACTIVITY_TYPES } from '@/constants/enums'
import { cityNameOf } from '@/constants/regions'

const router = useRouter()
const route = useRoute()
const types = ACTIVITY_TYPES
const submitting = ref(false)
const cityPicker = ref(false)
const editId = computed(() => (route.query.id ? String(route.query.id) : ''))
const isEdit = computed(() => Boolean(editId.value))
const originalStartTime = ref('')
const cityLabel = computed({
  get: () => (form.cityCode ? cityNameOf(form.cityCode) : ''),
  set: () => {}
})

const form = reactive({
  title: '',
  activityType: '',
  startTime: '',
  endTime: '',
  locationName: '',
  description: '',
  cityCode: '',
  needCount: 2,
  genderLimit: 0,
  authLimit: 1,
  feeMode: 0,
  // 1=报名审核 2=直接参与拼单；选"拼单"类型时自动切成先到先得
  joinMode: 1
})

function onPickType(type) {
  form.activityType = type
  if (type === '拼单') form.joinMode = 2
}

function toServerTime(value) {
  if (!value) return undefined
  const normalized = value.length === 16 ? `${value}:00` : value
  return normalized.replace('T', ' ')
}

function validate() {
  if (!form.title.trim()) return '请填写标题'
  if (!form.activityType) return '请选择活动类型'
  if (!form.startTime) return '请选择开始时间'
  const start = new Date(toServerTime(form.startTime).replace(' ', 'T'))
  // 编辑时允许保留原来的开始时间（可能已经临近），只有改时间才要求 10 分钟以上
  const unchanged = isEdit.value && toServerTime(form.startTime) === originalStartTime.value
  if (Number.isNaN(start.getTime()) || (!unchanged && start.getTime() < Date.now() + 10 * 60 * 1000)) {
    return '开始时间需晚于当前 10 分钟以上'
  }
  if (!form.locationName.trim()) return '请填写活动地点'
  if (!/^\d{6}$/.test(form.cityCode)) return '请选择城市'
  if (form.needCount < 2 || form.needCount > 20) return '需要人数需在 2-20 之间'
  return ''
}

/** 把后端返回的 "2026-01-01T10:00:00" 转成 datetime-local 需要的 "2026-01-01T10:00" */
function toInputTime(value) {
  if (!value) return ''
  return String(value).replace(' ', 'T').slice(0, 16)
}

async function loadForEdit() {
  try {
    const data = await getDemand(editId.value)
    const demand = data?.demand
    if (!demand) {
      showToast('需求不存在或已删除')
      router.replace('/plaza')
      return
    }
    form.title = demand.title || ''
    form.activityType = demand.activityType || ''
    form.startTime = toInputTime(demand.startTime)
    originalStartTime.value = toServerTime(form.startTime) || ''
    form.endTime = toInputTime(demand.endTime)
    form.locationName = demand.locationName || ''
    form.description = demand.description || ''
    form.cityCode = demand.cityCode || ''
    form.needCount = Number(demand.needCount || 2)
    form.genderLimit = Number(demand.genderLimit || 0)
    form.authLimit = Number(demand.authLimit || 1)
    form.feeMode = Number(demand.feeMode || 0)
    form.joinMode = Number(demand.joinMode || (demand.activityType === '拼单' ? 2 : 1))
  } catch (e) {
    showToast(e.message)
  }
}

function onSelectCity({ code }) {
  form.cityCode = code
}

async function onSubmit() {
  const message = validate()
  if (message) {
    showToast(message)
    return
  }
  submitting.value = true
  const payload = {
    title: form.title.trim(),
    activityType: form.activityType,
    startTime: toServerTime(form.startTime),
    endTime: toServerTime(form.endTime),
    locationName: form.locationName.trim(),
    description: form.description.trim() || undefined,
    cityCode: form.cityCode,
    needCount: Number(form.needCount),
    genderLimit: Number(form.genderLimit),
    authLimit: Number(form.authLimit),
    feeMode: Number(form.feeMode),
    joinMode: Number(form.joinMode)
  }
  try {
    if (isEdit.value) {
      await updateDemand(editId.value, payload)
      showSuccessToast('修改已保存')
      router.replace(`/demand/${editId.value}`)
      return
    }
    const data = await createDemand(payload)
    showSuccessToast(data?.status === 1 ? '已提交，审核中' : '发布成功')
    router.replace(`/demand/${data.demandId}`)
  } catch (e) {
    showToast(e.message)
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  if (isEdit.value) loadForEdit()
})
</script>

<style scoped>
.publish__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  font-size: 14px;
}

.publish__row--block {
  flex-direction: column;
  align-items: flex-start;
}

.publish__label {
  color: #1f2329;
  flex: 0 0 auto;
}

.publish__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.publish__chip {
  padding: 4px 10px;
}

.publish__tip {
  margin: 8px 0 0;
  line-height: 1.6;
}

.publish__hint {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
}
</style>
