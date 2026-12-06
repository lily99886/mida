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

  it('拼单入口走真后端，/demands/joinable 不能被当成需求详情', () => {
    const cfg = config('/demands/joinable', 'get')
    cfg.params = { size: 10 }
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/demands/joinable')
    expect(cfg.baseURL).toBe('/api/v1')
    // 必须是列表类型：落成 detail 会把游标分页对象当成单个需求归一化
    expect(cfg.__hybridV1Type).toBe('demand-list')

    for (const [url, method] of [
      ['/demands/66/join', 'post'],
      ['/demands/66/join-eligibility', 'get'],
      ['/demands/66/participants', 'get']
    ]) {
      const item = config(url, method)
      expect(adaptHybridRequest(item), `${method} ${url}`).toBe(true)
      expect(item.url, `${method} ${url}`).toBe(url)
      expect(item.baseURL).toBe('/api/v1')
    }
  })

  it('订单物流进度与待发货数量走真后端，落 Mock 会得到空数据', () => {    for (const url of ['/goods-orders/G009DDAC80B7595F5BCE1715A/tracks', '/goods-orders/to-ship/count']) {
      const cfg = config(url, 'get')
      expect(adaptHybridRequest(cfg), url).toBe(true)
      expect(cfg.url).toBe(url)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('订单列表把 status 一并带过去，卖家「待发货」筛选才不会被分页吃掉', () => {
    const cfg = config('/goods-orders', 'get')
    cfg.params = { role: 2, size: 10, status: 1 }
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.params.status).toBe(1)
    expect(cfg.params.role).toBe(2)
  })

  it('我的举报与我的申请走真后端，落 Mock 会看不到驳回原因', () => {
    for (const [url, method] of [
      ['/reports/mine', 'get'],
      ['/audit/tasks', 'get']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('闲置修改重提走 PUT /api/v1/goods/{id}', () => {
    const cfg = config('/goods/9001', 'put')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/goods/9001')
    expect(cfg.baseURL).toBe('/api/v1')
    expect(cfg.method).toBe('put')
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

  it('二手发布/列表/详情/下架/下单/订单列表都走 /api/v1/goods*，落 Mock 就会拿假等级报 1003', () => {
    for (const [url, method] of [
      ['/goods', 'get'],
      ['/goods/2129478522904248322', 'get'],
      ['/goods', 'post'],
      ['/goods/2129478522904248322/off', 'patch'],
      ['/goods/2129478522904248322/orders', 'post'],
      ['/goods-orders', 'get'],
      ['/goods-orders/MF1/shipping', 'post'],
      ['/goods-orders/MF1/receipt', 'post'],
      ['/goods-orders/MF1/cancellation', 'post'],
      ['/payments', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL, `${method} ${url}`).toBe('/api/v1')
      expect(cfg.__hybridV1Type, `${method} ${url}`).toBe('plain')
    }
  })

  it('二手列表参数完整透传（含 mine），状态码不由 hybrid 二次映射', () => {
    const list = config('/goods', 'get')
    list.params = {
      size: 10,
      mine: 1,
      category: '教材',
      cityCode: '513401',
      keyword: '耳机',
      sort: 'price_asc',
      cursor: '9'
    }
    expect(adaptHybridRequest(list)).toBe(true)
    expect(list.params).toEqual({
      size: 10,
      cursor: '9',
      category: '教材',
      cityCode: '513401',
      keyword: '耳机',
      sort: 'price_asc',
      mine: 1
    })

    // 后端 0=在售；hybrid 若转成 1，secondhand.js 会把 1 当成"已售出"
    const resp = adaptHybridResponse({
      data: { code: 0, data: { list: [{ goodsId: '1', status: 0 }], nextCursor: '', hasMore: false } },
      config: list
    })
    expect(resp.data.data.list[0].status).toBe(0)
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

  it('群聊管理（建群/拉人/踢人/改名/退群/解散）都走 /api/v1，漏映射会报「会话不存在」', () => {
    const cases = [
      ['/sessions/groups', 'post', 'session-create'],
      ['/sessions/2129455799863975938/members', 'post', 'group-member-change'],
      ['/sessions/2129455799863975938/members/2129460000000000102', 'delete', 'group-member-change'],
      ['/sessions/2129455799863975938/quit', 'post', 'plain'],
      ['/sessions/2129455799863975938', 'put', 'plain'],
      ['/sessions/2129455799863975938', 'delete', 'plain']
    ]
    for (const [url, method, type] of cases) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL, `${method} ${url}`).toBe('/api/v1')
      expect(cfg.__hybridV1Type, `${method} ${url}`).toBe(type)
    }
  })

  it('群成员补昵称/头像，雪花 ID 转字符串后才和"我"比得上', () => {
    const cfg = config('/sessions/2129455799863975938', 'get')
    adaptHybridRequest(cfg)
    // 后端已把 Long 序列化成字符串（芋道 Jackson 配置），这里断言的是"归一化后仍是字符串"
    const resp = adaptHybridResponse({
      data: {
        code: 0,
        data: {
          session: { sessionId: '2129455799863975938', type: 2, name: '周末羽毛球群', memberCount: 2 },
          members: [
            { userId: '2129455799863975938', role: 1, nickname: '林晚', avatarUrl: '', authLevel: 3 },
            { userId: '2129460000000000102', role: 0, nickname: '许清和', avatarUrl: '', authLevel: 2 }
          ]
        }
      },
      config: cfg
    })
    expect(resp.data.data.session.sessionId).toBe('2129455799863975938')
    expect(resp.data.data.members[0].userId).toBe('2129455799863975938')
    expect(resp.data.data.members[0].nickname).toBe('林晚')
  })

  it('实名状态与密码状态走真后端：落 Mock 会导致"已实名却显示未认证"', () => {
    for (const [url, method] of [
      ['/auth/identity', 'get'],
      ['/auth/password', 'get'],
      ['/auth/password', 'put'],
      ['/auth/pay-password', 'get'],
      ['/auth/pay-password', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.baseURL, `${method} ${url}`).toBe('/api/v1')
    }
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

    // 新后端返回 { demand, signupStatus }：报名状态跟着详情回，前端不再拉报名列表（非参与者会 1004）
    const wrapped = adaptHybridResponse(
      wrap('demand-detail', {
        demand: { demandId: 10, publisherId: 4, status: 1, rejectReason: '', createTime: '2026-12-06 10:00:00' },
        signupStatus: 0
      })
    )
    expect(wrapped.data.data.demand.demandId).toBe('10')
    expect(wrapped.data.data.signupStatus).toBe(0)

    const nearby = adaptHybridResponse(
      wrap('nearby-list', { list: [{ userId: 7, distanceKm: 1.24 }], nextCursor: '', hasMore: false })
    )
    expect(nearby.data.data.list[0].userId).toBe('7')
    expect(nearby.data.data.list[0].distance).toBe('1.2km')
    expect(nearby.data.data.list[0].schoolName).toBe('')
  })

  it('所有支付入口都走真后端：落 Mock 会拿本地假支付密码校验，输对也报 5003', () => {
    // 这些路径少一条，对应页面就会出现「输入已存支付密码仍支付失败」
    for (const [url, method] of [
      ['/value-added-orders', 'post'],
      ['/membership', 'get'],
      ['/membership/orders', 'get'],
      ['/membership/orders', 'post'],
      ['/wallet', 'get'],
      ['/wallet/recharges', 'post'],
      ['/payments', 'post'],
      ['/payments', 'get'],
      ['/payments/V123', 'get'],
      ['/goods/2129/orders', 'post'],
      ['/transfers', 'post'],
      ['/splits/2129/confirmations', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.url, `${method} ${url}`).toBe(url)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('会员下单把 planId / payPassword 原样交给后端，不能改写成丢密码的建单请求', () => {
    const cfg = { url: '/membership/orders', method: 'post', data: { planId: 'monthly', payPassword: '111111' }, params: {}, headers: {} }
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/membership/orders')
    expect(cfg.baseURL).toBe('/api/v1')
    expect(cfg.data).toEqual({ planId: 'monthly', payPassword: '111111' })
    expect(cfg.__hybridV1Type).toBe('membership-order')
  })

  it('会员状态响应保留 status/套餐，时间统一成页面能解析的格式', () => {
    const resp = adaptHybridResponse({
      data: {
        code: 0,
        data: {
          status: 1,
          planId: 'monthly',
          planName: '基础会员',
          expireAt: 1799221765000,
          hasPayPassword: true,
          packages: [{ packageId: 1, planId: 'monthly', name: '基础会员', months: 1, days: 30, price: 9.9 }]
        }
      },
      config: { __hybridV1: true, __hybridV1Type: 'membership', method: 'get', params: {} }
    })
    const data = resp.data.data
    expect(data.status).toBe(1)
    expect(data.planId).toBe('monthly')
    expect(data.expireAt).toMatch(/^\d{4}-\d{2}-\d{2}T/)
    expect(data.packages).toHaveLength(1)
  })
})
