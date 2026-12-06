<template>
  <div class="cursor-list">
    <van-list
      v-model:loading="innerLoading"
      :finished="!hasMore"
      :finished-text="list.length ? finishedText : ''"
      @load="onLoad"
    >
      <template v-if="visibleList.length">
        <div
          :class="['cursor-list__items', { 'cursor-list__items--grid': columns > 1 }]"
          :style="columns > 1 ? { '--cursor-cols': columns } : null"
        >
          <div v-for="(item, index) in visibleList" :key="keyOf(item, index)" class="cursor-list__item">
            <slot name="item" :item="item" :index="index" />
          </div>
        </div>
      </template>
    </van-list>

    <StateView
      v-if="!visibleList.length"
      :loading="loading"
      :error="error"
      :empty="emptyState"
      :empty-text="emptyTextValue"
      @retry="refresh"
    >
      <template #empty>
        <slot name="empty" />
      </template>
    </StateView>
  </div>
</template>

<script setup>
import { computed, onMounted } from 'vue'
import StateView from './StateView.vue'
import { useCursorList } from '@/composables/useCursorList'

const props = defineProps({
  fetcher: { type: Function, required: true },
  size: { type: Number, default: 10 },
  rowKey: { type: String, default: 'id' },
  columns: { type: Number, default: 1 },
  emptyText: { type: String, default: '暂无内容' },
  finishedText: { type: String, default: '没有更多了' },
  filter: { type: Function, default: null },
  filteredEmptyText: { type: String, default: '没有匹配结果' }
})

const { list, loading, error, hasMore, empty, load, refresh, patchItem, removeItem } = useCursorList(
  props.fetcher,
  { size: props.size }
)

const visibleList = computed(() =>
  props.filter ? list.value.filter((item) => props.filter(item)) : list.value
)

const emptyState = computed(() => !loading.value && !error.value && visibleList.value.length === 0)

const emptyTextValue = computed(() =>
  props.filter && list.value.length ? props.filteredEmptyText : props.emptyText
)

const innerLoading = computed({
  get: () => loading.value,
  set: (value) => {
    loading.value = value
  }
})

function keyOf(item, index) {
  return item?.[props.rowKey] ?? item?.id ?? item?.no ?? `row-${index}`
}

function onLoad() {
  load(false)
}

// 有些页面（如“我的搭子”）列表初始高度为 0，van-list 的自动检测不一定触发，挂载后主动拉第一页。
onMounted(() => {
  if (!list.value.length && hasMore.value && !loading.value) load(false)
})

defineExpose({ refresh, patchItem, removeItem })
</script>

<style scoped>
.cursor-list__item + .cursor-list__item {
  margin-top: 10px;
}

.cursor-list__items--grid {
  display: grid;
  grid-template-columns: repeat(var(--cursor-cols, 2), minmax(0, 1fr));
  gap: 12px;
}

/* 窄屏一律回到两列，保证卡片里有足够宽度放标题/价格 */
@media (max-width: 640px) {
  .cursor-list__items--grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
  }
}

.cursor-list__items--grid .cursor-list__item {
  margin: 0;
  min-width: 0;
  display: flex;
}

.cursor-list__items--grid .cursor-list__item > * {
  width: 100%;
}
</style>
