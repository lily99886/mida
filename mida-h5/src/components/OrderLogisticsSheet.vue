<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    :style="{ height: '72%' }"
    @update:show="$emit('update:show', $event)"
  >
    <div class="logistics">
      <div class="logistics__head">
        <div class="logistics__title">{{ order?.itemTitle || '交易进度' }}</div>
        <div class="logistics__no">订单号 {{ order?.orderNo || '—' }}</div>
        <div v-if="shipText" class="logistics__ship">{{ shipText }}</div>
      </div>

      <div v-if="loading" class="logistics__loading"><van-loading size="20" /></div>

      <div v-else-if="nodes.length" class="timeline">
        <div
          v-for="(node, index) in nodes"
          :key="node.node"
          class="timeline__item"
          :class="{ 'timeline__item--active': index === 0 }"
        >
          <span class="timeline__dot" />
          <div class="timeline__body">
            <div class="timeline__title">{{ node.title }}</div>
            <div v-if="node.content" class="timeline__content">{{ node.content }}</div>
            <div class="timeline__time">{{ node.timeText }}</div>
          </div>
        </div>
      </div>

      <van-empty v-else description="还没有物流进度" image-size="80" />
    </div>
  </van-popup>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { getSecondhandOrderTracks } from '@/api/secondhand'
import { SECONDHAND_TRACK_NODES } from '@/constants/secondhand'

const props = defineProps({
  show: { type: Boolean, default: false },
  order: { type: Object, default: null }
})
defineEmits(['update:show'])

const loading = ref(false)
const rows = ref([])

const shipText = computed(() => {
  const order = props.order
  if (!order) return ''
  if (order.deliveryTypeText === '面交' || Number(order.deliveryType) === 2) return '交付方式：当面交付'
  const parts = [order.shipCompany, order.trackingNo].filter(Boolean)
  return parts.length ? `物流：${parts.join(' ')}` : ''
})

/** 最新节点在最上面（和闲鱼一致），进度感靠首行高亮表示"当前状态" */
const nodes = computed(() =>
  rows.value
    .map((row) => ({
      node: Number(row.node),
      title: SECONDHAND_TRACK_NODES[Number(row.node)]?.title || row.title || '进度更新',
      content: row.content || '',
      timeText: formatTime(row.happenTime)
    }))
    .sort((a, b) => b.node - a.node)
)

function formatTime(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 16)
}

async function load() {
  if (!props.order?.orderNo) return
  loading.value = true
  try {
    rows.value = await getSecondhandOrderTracks(props.order.orderNo)
  } catch (e) {
    rows.value = []
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.show, props.order?.orderNo],
  ([visible, orderNo]) => {
    if (visible && orderNo) load()
  },
  { immediate: true }
)
</script>

<style scoped>
.logistics {
  height: 100%;
  overflow-y: auto;
  padding: 20px 16px 28px;
  background: #fff;
}

.logistics__head {
  padding-bottom: 14px;
  border-bottom: 1px solid #f2f3f5;
}

.logistics__title {
  font-size: 16px;
  font-weight: 600;
  color: #1d2129;
}

.logistics__no {
  margin-top: 4px;
  font-size: 12px;
  color: #86909c;
}

.logistics__ship {
  margin-top: 8px;
  padding: 6px 10px;
  border-radius: 8px;
  background: #f7f8fa;
  font-size: 12px;
  color: #4e5969;
}

.logistics__loading {
  display: flex;
  justify-content: center;
  padding: 40px 0;
}

.timeline {
  padding-top: 18px;
}

.timeline__item {
  position: relative;
  display: flex;
  gap: 10px;
  padding: 0 0 20px 4px;
}

.timeline__item::before {
  content: '';
  position: absolute;
  left: 9px;
  top: 14px;
  bottom: 0;
  width: 1px;
  background: #e5e6eb;
}

.timeline__item:last-child::before {
  display: none;
}

.timeline__dot {
  position: relative;
  flex: 0 0 11px;
  width: 11px;
  height: 11px;
  margin-top: 4px;
  border-radius: 50%;
  background: #c9cdd4;
}

.timeline__item--active .timeline__dot {
  background: #ff6b2c;
  box-shadow: 0 0 0 3px rgba(255, 107, 44, 0.16);
}

.timeline__body {
  flex: 1;
  min-width: 0;
}

.timeline__title {
  font-size: 14px;
  color: #4e5969;
}

.timeline__item--active .timeline__title {
  color: #ff6b2c;
  font-weight: 600;
}

.timeline__content {
  margin-top: 3px;
  font-size: 13px;
  color: #4e5969;
  line-height: 1.5;
  word-break: break-all;
}

.timeline__time {
  margin-top: 3px;
  font-size: 12px;
  color: #c9cdd4;
}
</style>
