import { beforeAll, describe, expect, it, vi } from 'vitest'

let adaptHybridRequest
let adaptHybridResponse

beforeAll(async () => {
  vi.stubEnv('VITE_API_MODE', 'hybrid')
  vi.resetModules()
  ;({ adaptHybridRequest, adaptHybridResponse } = await import('@/api/hybrid'))
})

function config(url, method) {
  return { url, method, data: undefined, params: {}, headers: {} }
}

describe('混合模式后端路径映射', () => {
  it('广场/需求走 /api/v1/demands，不再改写成后端不存在的 /demand/page', () => {
    for (const [url, method] of [
      ['/demands', 'get'],
      ['/demands', 'post'],
      ['/demands/88', 'get'],
      ['/demands/88/signups', 'post'],
      ['/demands/88/progress', 'get']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('附近、滑动、定位上报、举报都透传到 /api/v1 同名路径', () => {
    for (const [url, method] of [
      ['/nearby/users', 'get'],
      ['/matches/swipes', 'post'],
      ['/users/location', 'post'],
      ['/reports', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('附近的人保留 cursor/size/gender，不再被改写成经纬度查询', () => {
    const cfg = config('/nearby/users', 'get')
    cfg.params = { cursor: '120', size: 10, gender: 2, cityCode: '440300', radius: 3000 }
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.params).toEqual({ cursor: '120', size: 10, gender: 2, cityCode: '440300', radius: 3000 })
    expect(cfg.baseURL).toBe('/api/v1')
  })

  it('支付订单查询走 v1 orders', () => {
    const cfg = config('/orders/MF123', 'get')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/orders/MF123')
    expect(cfg.baseURL).toBe('/api/v1')
  })

  it('二手线下确认走 goods-orders confirm', () => {
    const cfg = config('/goods-orders/2127/confirm', 'patch')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/goods-orders/2127/confirm')
    expect(cfg.baseURL).toBe('/api/v1')
    expect(cfg.__hybridV1Type).toBe('goods-order-confirm')
  })

  it('动态、关注、主页配置和拼单走 v1', () => {
    for (const [url, method] of [
      ['/feeds', 'get'],
      ['/posts/1/likes', 'post'],
      ['/users/2/follows', 'post'],
      ['/homepages/config', 'put'],
      ['/splits/9', 'get'],
      ['/value-added-orders', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('认证接口走 /api/v1，走 app-api 会被鉴权过滤器挡成 401「账号未登录」', () => {
    for (const [url, method] of [
      ['/auth/sms-codes', 'post'],
      ['/auth/sessions', 'post'],
      ['/auth/password-sessions', 'post'],
      ['/auth/registrations', 'post'],
      ['/auth/verifications', 'post'],
      ['/users/profile', 'get']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.baseURL, `${method} ${url}`).toBe('/api/v1')
    }
  })

  it('名片走 /api/v1/users/{id}/card，漏映射会落到 mock 报 1004「无权访问该资源」', () => {
    const cfg = config('/users/2129460000000000102/card', 'get')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.baseURL).toBe('/api/v1')
    expect(cfg.url).toBe('/users/2129460000000000102/card')
    expect(cfg.__hybridV1Type).toBe('user-card')

    const resp = adaptHybridResponse({
      data: {
        code: 0,
        data: {
          userId: '2129460000000000102',
          nickname: '林晚',
          authLevel: 3,
          schoolId: 2,
          distanceKm: 0.5683,
          distance: '568m'
        }
      },
      config: cfg
    })
    expect(resp.data.data.userId).toBe('2129460000000000102')
    expect(resp.data.data.schoolName).toBe('学校 2')
    expect(resp.data.data.distance).toBe('568m')
  })

  it('搭子列表/删搭子/建会话都走 /api/v1，漏映射会让好友关系停留在 Mock 里', () => {
    const list = config('/matches', 'get')
    list.params = { size: 20 }
    expect(adaptHybridRequest(list)).toBe(true)
    expect(list.url).toBe('/matches')
    expect(list.baseURL).toBe('/api/v1')
    expect(list.__hybridV1Type).toBe('matches-list')

    // 删搭子必须打到真后端，否则 match 行还在 → 删了好友仍是好友、还能进私聊
    const remove = config('/matches/2129460000000000102', 'delete')
    expect(adaptHybridRequest(remove)).toBe(true)
    expect(remove.url).toBe('/matches/2129460000000000102')
    expect(remove.baseURL).toBe('/api/v1')

    // 二手「聊一聊」：POST /sessions 复用/新建两人单聊
    const create = config('/sessions', 'post')
    expect(adaptHybridRequest(create)).toBe(true)
    expect(create.url).toBe('/sessions')
    expect(create.baseURL).toBe('/api/v1')
    expect(create.__hybridV1Type).toBe('session-create')
  })

  it('搭子列表与陌生人口径：会话 stranger 只认布尔，ID 统一成字符串', () => {
    const wrap = (type, data) => ({
      data: { code: 0, data },
      config: { __hybridV1: true, __hybridV1Type: type, method: 'get', params: {} }
    })

    const matches = adaptHybridResponse(
      wrap('matches-list', {
        list: [{ matchId: '2129455799863975938', userId: '2129460000000000102', sessionId: '', nickname: '林晚' }],
        nextCursor: '',
        hasMore: false
      })
    )
    expect(matches.data.data.list[0].userId).toBe('2129460000000000102')
    expect(matches.data.data.list[0].sessionId).toBe('')

    const sessions = adaptHybridResponse(
      wrap('sessions', {
        list: [
          { sessionId: '2129463138390228993', type: 1, peerUserId: '2129460000000000102', stranger: true },
          { sessionId: '2129463506851446786', type: 1, peerUserId: '2129460000000000104', stranger: false },
          { sessionId: '2129455799863975938', type: 2, stranger: null }
        ],
        nextCursor: '',
        hasMore: false
      })
    )
    expect(sessions.data.data.list[0].stranger).toBe(true)
    expect(sessions.data.data.list[1].stranger).toBe(false)
    // null/undefined 不能被当成"是陌生人"或"是好友"，统一按布尔 false
    expect(sessions.data.data.list[2].stranger).toBe(false)
    expect(sessions.data.data.list[0].peerUserId).toBe('2129460000000000102')
  })

  it('需求列表/详情/附近响应仍被归一化成页面要的结构', () => {
    const wrap = (type, data) => ({
      data: { code: 0, data },
      config: { __hybridV1: true, __hybridV1Type: type, method: 'get', params: {} }
    })

    const list = adaptHybridResponse(
      wrap('demand-list', {
        list: [{ demandId: 9, publisherId: 3, createTime: '2026-12-06 10:00:00', title: '爬山' }],
        nextCursor: '',
        hasMore: false
      })
    )
    expect(list.data.data.list[0].demandId).toBe('9') // 雪花号转字符串，避免前端精度丢失
    expect(list.data.data.list[0].publisherId).toBe('3')
    expect(list.data.data.list[0].createdAt).toBeTruthy()

    const detail = adaptHybridResponse(wrap('demand-detail', { demandId: 9, createTime: '2026-12-06 10:00:00' }))
    expect(detail.data.data.demand.demandId).toBe('9')
    expect(detail.data.data).toHaveProperty('signupStatus')

    const nearby = adaptHybridResponse(
      wrap('nearby-list', { list: [{ userId: 7, distanceKm: 1.24 }], nextCursor: '', hasMore: false })
    )
    expect(nearby.data.data.list[0].userId).toBe('7')
    expect(nearby.data.data.list[0].distance).toBe('1.2km')
    expect(nearby.data.data.list[0].schoolName).toBe('')
  })
})
