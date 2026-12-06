import { beforeEach, describe, expect, it } from 'vitest'
import {
  appendLocalMessage,
  clearLocalChats,
  ensureLocalThread,
  getLocalThread,
  isLocalSessionId,
  isRealSessionId,
  listLocalMessages,
  listLocalThreads,
  localSessionIdFor,
  pruneLocalThreads,
  removeLocalThread
} from '@/utils/localChat'

describe('local friend chat', () => {
  beforeEach(() => {
    localStorage.clear()
    clearLocalChats()
  })

  it('creates a stable local session id per friend', () => {
    expect(localSessionIdFor('2001')).toBe('local-2001')
    expect(isLocalSessionId('local-2001')).toBe(true)
    expect(isRealSessionId('local-2001')).toBe(false)
    expect(isRealSessionId('2127000000000002001')).toBe(true)
    expect(isRealSessionId('3001')).toBe(false)
  })

  it('keeps one thread per friend and preserves messages on re-open', () => {
    const first = ensureLocalThread({ userId: '2001', nickname: '林一', authLevel: 3 })
    expect(first.sessionId).toBe('local-2001')
    expect(first.title).toBe('林一')

    appendLocalMessage(first.sessionId, { senderId: '2411030055', content: '周六还去吗？' })
    const again = ensureLocalThread({ userId: '2001', nickname: '林一' })
    expect(again.sessionId).toBe(first.sessionId)
    expect(again.lastMessage.content).toBe('周六还去吗？')
    expect(getLocalThread(first.sessionId).title).toBe('林一')
  })

  it('appends messages with increasing sequence and updates the preview', () => {
    const thread = ensureLocalThread({ userId: '2002', nickname: '周舟' })
    appendLocalMessage(thread.sessionId, { senderId: '1', content: '你好' })
    appendLocalMessage(thread.sessionId, { senderId: '2', content: '在的' })
    const rows = listLocalMessages(thread.sessionId)
    expect(rows.map((item) => item.seq)).toEqual([1, 2])
    expect(rows[1].content).toBe('在的')
    expect(getLocalThread(thread.sessionId).lastMessage.content).toBe('在的')
  })

  it('lists threads by latest activity', () => {
    const a = ensureLocalThread({ userId: '2001', nickname: '林一' })
    const b = ensureLocalThread({ userId: '2002', nickname: '周舟' })
    appendLocalMessage(a.sessionId, { senderId: '1', content: 'A', createdAt: '2026-11-29 10:00:00' })
    appendLocalMessage(b.sessionId, { senderId: '1', content: 'B', createdAt: '2026-11-29 11:00:00' })
    expect(listLocalThreads().map((item) => item.sessionId)).toEqual([b.sessionId, a.sessionId])
  })

  // 删好友后本地会话必须一起消失，否则消息列表会一直显示"还没聊过"（删了还在的根因）
  it('drops the local thread and its messages when the friend is removed', () => {
    const thread = ensureLocalThread({ userId: '2001', nickname: '林一' })
    appendLocalMessage(thread.sessionId, { senderId: '2411030055', content: '周六还去吗？' })

    expect(removeLocalThread('2001')).toBe(true)
    expect(getLocalThread(thread.sessionId)).toBeNull()
    expect(listLocalThreads()).toHaveLength(0)
    expect(listLocalMessages(thread.sessionId)).toEqual([])

    // 重复删除是无害的
    expect(removeLocalThread('2001')).toBe(false)
  })

  it('prunes local threads whose friend is no longer in the friend list', () => {
    const a = ensureLocalThread({ userId: '2001', nickname: '林一' })
    const b = ensureLocalThread({ userId: '2002', nickname: '周舟' })
    appendLocalMessage(a.sessionId, { senderId: '1', content: 'A' })
    appendLocalMessage(b.sessionId, { senderId: '1', content: 'B' })

    expect(pruneLocalThreads(['2002'])).toBe(1)
    expect(listLocalThreads().map((item) => item.sessionId)).toEqual([b.sessionId])
    expect(listLocalMessages(a.sessionId)).toEqual([])
  })

  it('does not prune when the friend list is unavailable', () => {
    const a = ensureLocalThread({ userId: '2001', nickname: '林一' })
    // 好友接口异常时传 null —— 不能把本地会话清空，否则离线打开就丢记录
    expect(pruneLocalThreads(null)).toBe(0)
    expect(listLocalThreads().map((item) => item.sessionId)).toEqual([a.sessionId])
  })
})
