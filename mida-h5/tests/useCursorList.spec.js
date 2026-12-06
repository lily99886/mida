import { describe, expect, it } from 'vitest'
import { useCursorList } from '@/composables/useCursorList'

function makeFetcher(pages) {
  let index = 0
  return async () => {
    await Promise.resolve()
    const page = pages[index] || { list: [], nextCursor: '', hasMore: false }
    index += 1
    return page
  }
}

describe('useCursorList', () => {
  it('appends pages and stops when hasMore is false', async () => {
    const fetcher = makeFetcher([
      { list: [{ id: 1 }, { id: 2 }], nextCursor: 'c2', hasMore: true },
      { list: [{ id: 3 }], nextCursor: '', hasMore: false }
    ])
    const cursorList = useCursorList(fetcher, { size: 2 })

    await cursorList.load(true)
    expect(cursorList.list.value).toHaveLength(2)
    expect(cursorList.hasMore.value).toBe(true)

    await cursorList.load(false)
    expect(cursorList.list.value).toHaveLength(3)
    expect(cursorList.hasMore.value).toBe(false)

    await cursorList.load(false)
    expect(cursorList.list.value).toHaveLength(3)
  })

  it('resets list and cursor on refresh', async () => {
    const fetcher = makeFetcher([
      { list: [{ id: 1 }], nextCursor: 'a', hasMore: true },
      { list: [{ id: 9 }], nextCursor: 'b', hasMore: true }
    ])
    const cursorList = useCursorList(fetcher)
    await cursorList.load(true)
    await cursorList.refresh()
    expect(cursorList.list.value).toEqual([{ id: 9 }])
    expect(cursorList.list.value).toHaveLength(1)
  })

  it('captures business errors without throwing', async () => {
    const fetcher = async () => {
      const error = new Error('认证等级不足')
      error.code = 1003
      throw error
    }
    const cursorList = useCursorList(fetcher)
    await cursorList.load(true)
    expect(cursorList.error.value?.code).toBe(1003)
    expect(cursorList.list.value).toHaveLength(0)
    expect(cursorList.empty.value).toBe(false)
  })

  it('marks empty list when response has no rows', async () => {
    const cursorList = useCursorList(makeFetcher([{ list: [], nextCursor: '', hasMore: false }]))
    await cursorList.load(true)
    expect(cursorList.empty.value).toBe(true)
    expect(cursorList.hasMore.value).toBe(false)
  })

  it('removes one row in place without refetching (刚成为搭子的人不该留在推荐位)', async () => {
    const fetcher = makeFetcher([
      { list: [{ userId: '1' }, { userId: '2' }, { userId: '3' }], nextCursor: '', hasMore: false }
    ])
    const cursorList = useCursorList(fetcher)
    await cursorList.load(true)

    cursorList.removeItem((item) => item.userId === '2')

    expect(cursorList.list.value.map((item) => item.userId)).toEqual(['1', '3'])
  })
})
