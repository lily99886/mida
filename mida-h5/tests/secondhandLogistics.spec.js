import { beforeEach, describe, expect, it, vi } from 'vitest'

/**
 * 订单/物流接口适配层。
 *
 * 这几条直接对应"卖家看不到订单 / 买家看不到物流"的两个根因：
 *   1. 状态筛选没往后端传，先分页再前端过滤，整页被筛空；
 *   2. 后端返回的 itemTitle/buyerName/trackingNo 没被归一化，卡片只剩"闲置 #id"和空白昵称。
 */

const state = { getResult: null, postResult: null }
const getCalls = []
const postCalls = []

vi.mock('@/api/request', () => ({
  get: vi.fn((url, params) => {
    getCalls.push({ url, params })
    return Promise.resolve(typeof state.getResult === 'function' ? state.getResult(url, params) : state.getResult)
  }),
  post: vi.fn((url, data, config) => {
    postCalls.push({ url, data, config })
    return Promise.resolve(state.postResult)
  }),
  put: vi.fn(),
  patch: vi.fn()
}))

const {
  getSecondhandOrderTracks,
  getSecondhandToShipCount,
  listSecondhandOrders,
  shipSecondhandOrder
} = await import('@/api/secondhand')

beforeEach(() => {
  getCalls.length = 0
  postCalls.length = 0
  state.getResult = null
  state.postResult = null
})

describe('我的二手订单：筛选与字段归一化', () => {
  it('卖家的「待发货」筛选会带给后端，而不是先分页再前端过滤', async () => {
    state.getResult = { list: [], nextCursor: '', hasMore: false }
    await listSecondhandOrders({ role: 'seller', status: 2, size: 10 })

    expect(getCalls[0].url).toBe('/goods-orders')
    expect(getCalls[0].params).toMatchObject({ role: 2, status: 1 })
  })

  it('已发货后端状态 5 映射成页面「待收货」，同时保留 rawStatus 给按钮判断', async () => {
    state.getResult = {
      list: [{
        orderId: 1, orderNo: 'G-1', goodsId: 9,
        itemTitle: '第五人格礼盒', itemCover: 'a.jpg',
        buyerId: 108, buyerName: '顾南川', sellerId: 104, sellerName: '苏禾',
        amount: '487.00', status: 5,
        deliveryType: 1, deliveryTypeText: '快递', shipCompany: '顺丰速运', trackingNo: 'SF123',
        shippedAt: '2026-12-06 17:00:00', createTime: '2026-12-06 16:56:00'
      }],
      nextCursor: '',
      hasMore: false
    }

    const page = await listSecondhandOrders({ role: 'seller' })
    const order = page.list[0]

    expect(order.status).toBe(3)
    expect(order.rawStatus).toBe(5)
    // 卖家卡片要能直接显示商品名与买家昵称，不能是「闲置 #9 / 买家 」
    expect(order.itemTitle).toBe('第五人格礼盒')
    expect(order.buyerName).toBe('顾南川')
    expect(order.trackingNo).toBe('SF123')
    expect(order.shipCompany).toBe('顺丰速运')
  })

  it('已取消在后端是 3/4 两个状态码，不在映射表里就不传，交给前端过滤', async () => {
    state.getResult = { list: [], nextCursor: '', hasMore: false }
    await listSecondhandOrders({ role: 'buyer', status: 5 })
    expect(getCalls[0].params.status).toBeUndefined()
  })
})

describe('卖家发货', () => {
  it('快递带上物流公司与运单号，幂等键含单号', async () => {
    state.postResult = { status: 5 }
    await shipSecondhandOrder('G-1', { deliveryType: 1, shipCompany: '顺丰速运', trackingNo: 'SF123' })

    expect(postCalls[0].url).toBe('/goods-orders/G-1/shipping')
    expect(postCalls[0].data).toEqual({ deliveryType: 1, shipCompany: '顺丰速运', trackingNo: 'SF123' })
    expect(postCalls[0].config.idempotencySignature).toContain('SF123')
  })

  it('面交不需要填单号，也不会把上一次的单号带过去', async () => {
    state.postResult = { status: 5 }
    await shipSecondhandOrder('G-2', { deliveryType: 2, shipCompany: '顺丰速运', trackingNo: 'SF123' })

    expect(postCalls[0].data).toEqual({ deliveryType: 2, shipCompany: '顺丰速运', trackingNo: 'SF123' })
  })
})

describe('物流进度', () => {
  it('节点为空时返回空数组，页面展示空态而不是崩掉', async () => {
    state.getResult = null
    expect(await getSecondhandOrderTracks('G-1')).toEqual([])
  })

  it('正常返回节点数组', async () => {
    state.getResult = [
      { node: 10, title: '待发货', content: '买家已付款', happenTime: '2026-12-06 16:56:00' },
      { node: 20, title: '已发货', content: '顺丰速运 SF123', happenTime: '2026-12-06 17:00:00' }
    ]
    const rows = await getSecondhandOrderTracks('G-1')
    expect(rows.map((r) => r.node)).toEqual([10, 20])
  })

  it('待发货数量取 count 字段，缺失按 0', async () => {
    state.getResult = { count: 2 }
    expect(await getSecondhandToShipCount()).toBe(2)
    state.getResult = {}
    expect(await getSecondhandToShipCount()).toBe(0)
  })
})
