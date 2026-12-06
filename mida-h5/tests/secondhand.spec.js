import { beforeEach, describe, expect, it, vi } from 'vitest'
import { handleMock } from '@/mock/handler'
import { loadState, resetState, saveState } from '@/mock/state'

function call(method, url, data, params) {
  return handleMock({ method, url, data, params })
}

describe('mock secondhand market', () => {
  beforeEach(() => {
    localStorage.clear()
    resetState()
  })

  it('lists only other sellers items on sale and supports category and keyword filters', () => {
    const all = call('GET', '/secondhand/items', null, { size: 20 })
    expect(all.code).toBe(0)
    expect(all.data.list).toHaveLength(5)
    expect(all.data.list.every((item) => item.status === 1)).toBe(true)
    expect(all.data.list.some((item) => item.itemId === 'S1006')).toBe(false)

    const search = call('GET', '/secondhand/items', null, { size: 20, keyword: '自行车' })
    expect(search.data.list).toHaveLength(1)
    expect(search.data.list[0].itemId).toBe('S1001')

    const sport = call('GET', '/secondhand/items', null, { size: 20, category: '运动' })
    expect(sport.data.list).toHaveLength(2)
  })

  it('returns item detail with seller information', () => {
    const result = call('GET', '/secondhand/items/S1001')
    expect(result.code).toBe(0)
    expect(result.data.item.title).toContain('自行车')
    expect(result.data.seller.nickname).toBe('阿甘')
    expect(result.data.seller.schoolName).toBe('西昌学院')
  })

  it('creates and pays an order, then marks the item sold', () => {
    const state = loadState()
    state.user.authLevel = 2
    saveState(state)

    const created = call('POST', '/secondhand/orders', { itemId: 'S1001' })
    expect(created.code).toBe(0)
    expect(created.data.order.status).toBe(1)
    expect(created.data.order.amount).toBe('320.00')

    const paid = call('POST', `/secondhand/orders/${created.data.order.orderNo}/payment`)
    expect(paid.code).toBe(0)
    expect(paid.data.order.status).toBe(2)

    const after = loadState()
    expect(after.wallet.available).toBe('960.00')
    expect(after.secondhandItems.find((item) => item.itemId === 'S1001').status).toBe(2)

    const buyerOrders = call('GET', '/secondhand/orders', null, { role: 'buyer', size: 20 })
    expect(buyerOrders.data.list.some((order) => order.orderNo === created.data.order.orderNo)).toBe(true)
  })

  it('lets the seller ship and the buyer confirm receipt', () => {
    const state = loadState()
    const order = state.secondhandOrders.find((item) => item.orderNo === 'SH20261128002')
    order.buyerId = state.user.userId
    order.buyerName = state.user.nickname
    saveState(state)

    const shipped = call('POST', `/secondhand/orders/${order.orderNo}/shipping`)
    expect(shipped.code).toBe(0)
    expect(shipped.data.order.status).toBe(3)

    const received = call('POST', `/secondhand/orders/${order.orderNo}/receipt`)
    expect(received.code).toBe(0)
    expect(received.data.order.status).toBe(4)

    const sellerOrders = call('GET', '/secondhand/orders', null, { role: 'seller', size: 20 })
    expect(sellerOrders.data.list.some((item) => item.orderNo === order.orderNo)).toBe(true)
  })

  it('publishes own items and opens a chat session with the seller', () => {
    const state = loadState()
    state.user.authLevel = 2
    saveState(state)

    const published = call('POST', '/secondhand/items', {
      title: '旧机械键盘，手感正常',
      price: 45,
      originalPrice: 199,
      category: '数码',
      condition: '七成新',
      cityCode: '513401',
      description: '青轴，送键帽'
    })
    expect(published.code).toBe(0)
    expect(published.data.item.status).toBe(1)
    expect(published.data.item.sellerId).toBe(state.user.userId)

    const mine = call('GET', '/secondhand/items', null, { mine: 1, size: 20 })
    expect(mine.data.list.some((item) => item.itemId === published.data.item.itemId)).toBe(true)

    const session = call('POST', '/sessions', { targetId: '2003', bizType: 3, bizNo: 'S1001' })
    expect(session.code).toBe(0)
    expect(session.data.sessionId).toBeTruthy()

    const detail = call('GET', `/sessions/${session.data.sessionId}`)
    expect(detail.data.members.some((member) => member.userId === '2003')).toBe(true)
  })
})

describe('createSecondhandItem 返回值形态（发布后跳详情页依赖）', () => {
  it('同时暴露 item.itemId 与 itemId，页面不会再读到 undefined', async () => {
    vi.resetModules()
    const post = vi.fn().mockResolvedValue({ goodsId: '2129480700289089537', status: 0 })
    vi.doMock('@/api/request', () => ({ get: vi.fn(), post, patch: vi.fn() }))
    const { createSecondhandItem } = await import('@/api/secondhand')

    const result = await createSecondhandItem({
      title: '先知黯',
      price: 487,
      category: '其他',
      cityCode: '513401',
      description: ''
    })

    // MarketPublish 读 result.item.itemId，旧实现只返回 { itemId } → 跳转时崩
    expect(result.item.itemId).toBe('2129480700289089537')
    expect(result.itemId).toBe('2129480700289089537')
    // 后端 0=在售，页面统一成 1
    expect(result.status).toBe(1)
    expect(result.item.status).toBe(1)

    // 发布报文体应是后端 /goods 的结构，不能夹带页面字段
    const body = post.mock.calls[0][1]
    expect(body).toMatchObject({ title: '先知黯', price: 487, category: '其他', cityCode: '513401' })
    expect(body).not.toHaveProperty('itemId')

    vi.doUnmock('@/api/request')
  })
})

describe('闲置审批状态（发布 → 待审批 → 驳回重提）', () => {
  it('发布返回 auditStatus=0，详情带回驳回原因与审批时间', async () => {
    vi.resetModules()
    const post = vi.fn().mockResolvedValue({ goodsId: '9001', status: 0, auditStatus: 0 })
    const get = vi.fn().mockResolvedValue({
      goods: {
        goodsId: '9001', sellerId: '1001', title: '被驳回的台灯', category: '生活',
        price: '20.00', status: 0, auditStatus: 2, rejectReason: '描述含联系方式，请改站内沟通',
        auditTime: '2026-12-06T10:30:00', images: [], viewCount: 0, createTime: '2026-12-06T09:00:00'
      },
      seller: { userId: '1001', nickname: '阿甘' }
    })
    vi.doMock('@/api/request', () => ({ get, post, patch: vi.fn(), put: vi.fn() }))
    const { createSecondhandItem, getSecondhandItem } = await import('@/api/secondhand')

    const created = await createSecondhandItem({ title: '台灯', price: 20, category: '生活', cityCode: '513401' })
    expect(created.auditStatus).toBe(0)
    expect(created.item.auditStatus).toBe(0)

    const detail = await getSecondhandItem('9001')
    expect(detail.item.auditStatus).toBe(2)
    expect(detail.item.rejectReason).toContain('联系方式')
    expect(detail.item.auditTime).toContain('2026-12-06')

    vi.doUnmock('@/api/request')
  })

  it('修改被驳回的闲置走 PUT /goods/{id}，不新建商品', async () => {
    vi.resetModules()
    const put = vi.fn().mockResolvedValue({ goodsId: '9001', status: 0, auditStatus: 0 })
    const post = vi.fn()
    vi.doMock('@/api/request', () => ({ get: vi.fn(), post, patch: vi.fn(), put }))
    const { updateSecondhandItemContent } = await import('@/api/secondhand')

    const result = await updateSecondhandItemContent('9001', {
      title: '修好的台灯', price: 18, category: '生活', cityCode: '513401', description: '只走站内沟通'
    })

    expect(put.mock.calls[0][0]).toBe('/goods/9001')
    expect(put.mock.calls[0][1]).toMatchObject({ title: '修好的台灯', price: 18 })
    expect(result.itemId).toBe('9001')
    expect(result.auditStatus).toBe(0)
    expect(post).not.toHaveBeenCalled()

    vi.doUnmock('@/api/request')
  })
})
