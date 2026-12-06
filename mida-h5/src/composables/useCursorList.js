import { computed, ref } from 'vue'

export function useCursorList(fetcher, { size = 10 } = {}) {
  const list = ref([])
  const cursor = ref('')
  const hasMore = ref(true)
  const loading = ref(false)
  const error = ref(null)

  const empty = computed(() => !loading.value && !error.value && list.value.length === 0)

  async function load(reset = false) {
    if (loading.value && !reset) return
    if (!reset && !hasMore.value) return
    if (reset) {
      cursor.value = ''
      hasMore.value = true
      error.value = null
    }
    loading.value = true
    try {
      const page = await fetcher({ cursor: cursor.value || undefined, size })
      const rows = page?.list || []
      list.value = reset ? rows : list.value.concat(rows)
      cursor.value = page?.nextCursor || ''
      hasMore.value =
        typeof page?.hasMore === 'boolean' ? page.hasMore : Boolean(page?.nextCursor)
      error.value = null
    } catch (e) {
      error.value = e
      hasMore.value = false
    } finally {
      loading.value = false
    }
  }

  function refresh() {
    return load(true)
  }

  function patchItem(predicate, updater) {
    const index = list.value.findIndex(predicate)
    if (index >= 0) {
      list.value[index] = { ...list.value[index], ...updater(list.value[index]) }
    }
  }

  /** 就地移除一条（如刚成为搭子的人不该继续留在推荐位），不重新请求、不打乱排序 */
  function removeItem(predicate) {
    list.value = list.value.filter((item) => !predicate(item))
  }

  return { list, loading, error, hasMore, empty, load, refresh, patchItem, removeItem }
}
