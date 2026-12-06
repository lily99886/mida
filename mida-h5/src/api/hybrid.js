const V1_BASE = import.meta.env.VITE_V1_BASE || '/api/v1'

export const HYBRID_MODE =
  String(import.meta.env.VITE_API_MODE || '').toLowerCase() === 'hybrid'

function cleanPath(url) {
  return String(url || '').split('?')[0].replace(/\/+$/, '')
}

function pad(value) {
  return String(value).padStart(2, '0')
}

function toDateTime(value) {
  if (value === null || value === undefined || value === '') return value
  if (typeof value === 'string' && !/^\d+$/.test(value)) return value
  const date = new Date(Number(value))
  if (Number.isNaN(date.getTime())) return value
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function normalizeDemand(item) {
  if (!item || typeof item !== 'object') return item
  return {
    ...item,
    demandId: item.demandId === undefined ? item.demandId : String(item.demandId),
    publisherId: item.publisherId === undefined ? item.publisherId : String(item.publisherId),
    startTime: toDateTime(item.startTime),
    endTime: toDateTime(item.endTime),
    createdAt: toDateTime(item.createTime || item.createdAt)
  }
}

function normalizeNearby(item) {
  if (!item || typeof item !== 'object') return item
  const distance =
    item.distance ??
    (item.distanceKm === undefined ? undefined : `${Number(item.distanceKm).toFixed(1)}km`)
  return {
    ...item,
    userId: String(item.userId),
    distance,
    schoolName: item.schoolName || (item.schoolId ? `学校 ${item.schoolId}` : '')
  }
}

function normalizeTransfer(item) {
  if (!item || typeof item !== 'object') return item
  return {
    ...item,
    transferId: item.transferId === undefined ? item.transferId : String(item.transferId),
    payerId: item.payerId === undefined ? item.payerId : String(item.payerId),
    payeeId: item.payeeId === undefined ? item.payeeId : String(item.payeeId),
    createdAt: toDateTime(item.createTime || item.createdAt),
    delayUntil: toDateTime(item.delayUntil)
  }
}

/**
 * 名片弹窗只展示脱敏摘要：后端给的是 schoolId + 距离字符串，
 * 页面用的是 schoolName / distance，这里补齐，避免弹窗显示"未公开"。
 */
function normalizeUserCard(item) {
  if (!item || typeof item !== 'object') return item
  const distance =
    item.distance ??
    (item.distanceKm === undefined || item.distanceKm === null
      ? ''
      : `${Number(item.distanceKm).toFixed(1)}km`)
  return {
    ...item,
    userId: item.userId === undefined ? item.userId : String(item.userId),
    schoolName: item.schoolName || (item.schoolId ? `学校 ${item.schoolId}` : ''),
    distance
  }
}

function normalizeSession(item) {
  if (!item || typeof item !== 'object') return item
  const type = Number(item.type)
  return {
    ...item,
    sessionId: String(item.sessionId),
    type,
    // 陌生人标记由后端按「有没有搭子关系」算，页面只认布尔值，别把 null/undefined 当好友
    stranger: item.stranger === true,
    peerUserId: item.peerUserId == null ? item.peerUserId : String(item.peerUserId),
    matchId: item.matchId == null ? item.matchId : String(item.matchId),
    title: type === 2 ? '搭子群聊' : '私聊',
    lastActiveTime: toDateTime(item.lastActiveTime),
    updatedAt: toDateTime(item.lastActiveTime || item.updatedAt),
    lastMessageAt: toDateTime(item.lastActiveTime || item.lastMessageAt)
  }
}

/**
 * 搭子列表（GET /matches）：后端字段已经是前端要的形状，
 * 这里只把 ID 统一成字符串、时间统一成 ISO，避免 19 位雪花号在页面比较时出偏差。
 */
function normalizeMatch(item) {
  if (!item || typeof item !== 'object') return item
  return {
    ...item,
    matchId: wiseId(item.matchId),
    userId: wiseId(item.userId),
    sessionId: item.sessionId == null || item.sessionId === '' ? '' : wiseId(item.sessionId),
    createdAt: toDateTime(item.createdAt)
  }
}

function wiseId(value) {
  return value === null || value === undefined ? value : String(value)
}

function normalizeMessage(item) {
  if (!item || typeof item !== 'object') return item
  return {
    ...item,
    messageId: String(item.messageId),
    sessionId: String(item.sessionId),
    senderId: String(item.senderId),
    createdAt: toDateTime(item.createdTime || item.createdAt),
    createdTime: toDateTime(item.createdTime)
  }
}

function useV1(config, url, originalPath, type, params) {
  config.url = url
  if (params !== undefined) config.params = params
  config.baseURL = V1_BASE
  config.__hybridV1 = true
  config.__hybridOriginalPath = originalPath
  config.__hybridV1Type = type || ''
  return true
}

/**
 * 把前端现有的 API 路径映射到后端真实接口，并统一走 /api/v1。
 * 返回 false 表示这条请求后端还没有，继续交给前端 Mock。
 */
export function adaptHybridRequest(config) {
  if (!HYBRID_MODE) return false

  const method = String(config.method || 'get').toUpperCase()
  const path = cleanPath(config.url)
  const params = { ...(config.params || {}) }
  let url = path

  if (
    path === '/auth/sms-codes' ||
    path === '/auth/email-codes' ||
    path === '/auth/email-sessions' ||
    path === '/auth/email-bind-sessions' ||
    path === '/auth/registrations' ||
    path === '/auth/sessions' ||
    path === '/auth/password-sessions' ||
    path === '/auth/sessions/refresh' ||
    path === '/auth/verifications' ||
    // 这三个以前漏了：请求落到前端 Mock，真实账号明明已实名，认证中心却一直显示「未认证」；
    // 安全中心/钱包也拿 Mock 的状态，已设过的密码被显示成「未设置」。
    path === '/auth/identity' ||
    path === '/auth/password' ||
    path === '/auth/pay-password'
  ) {
    // 认证路径和后端一致
  } else if (path === '/users/profile' && (method === 'GET' || method === 'PUT')) {
    url = '/auth/profile'
  } else if (path === '/demands' && method === 'GET') {
    /**
     * 后端就是 GET /api/v1/demands（cursor/size 游标分页），路径与前端一致。
     * 旧实现改写成 /demand/page 并发往 /app-api/mate，后端没有这个地址，
     * 广场首页直接报「请求地址不存在: /app-api/mate/demand/page」。
     */
    return useV1(config, path, path, 'demand-list', params)
  } else if (path === '/demands' && method === 'POST') {
    return useV1(config, path, path, 'demand-create')
  } else if (path === '/demands/joinable' && method === 'GET') {
    // 必须排在 /demands/{id} 前面：否则 "joinable" 会被当成需求 ID 去请求详情
    return useV1(config, path, path, 'demand-list', params)
  } else if (/^\/demands\/[^/]+$/.test(path) && method === 'GET') {
    return useV1(config, path, path, 'demand-detail')
  } else if (/^\/demands\/[^/]+\/signups$/.test(path) && method === 'GET') {
    return useV1(config, path, path, 'demand-signups')
  } else if (/^\/demands\//.test(path)) {
    // 报名/审核/成团/进度：后端路径与前端一致，响应前端也直接可用
    return useV1(config, path, path, 'plain')
  } else if (path === '/users/location' && method === 'POST') {
    // POST /api/v1/users/location（旧实现发往 /match/location，后端无此地址）
    return useV1(config, path, path, 'plain')
  } else if (path === '/nearby/users' && method === 'GET') {
    // GET /api/v1/nearby/users：参数与前端一致（cityCode/radius/gender/cursor/size），
    // 半径后端按米换算成公里，不需要前端再补经纬度默认值
    return useV1(config, path, path, 'nearby-list', params)
  } else if (path === '/matches/swipes' && method === 'POST') {
    // POST /api/v1/matches/swipes（旧实现发往 /match/swipes）
    return useV1(config, path, path, 'plain')
  } else if (path === '/reports' && method === 'POST') {
    // POST /api/v1/reports（旧实现发往 /report/create）
    return useV1(config, path, path, 'plain')
  } else if (path === '/reports/mine' && method === 'GET') {
    // 我的举报：审批状态 + 驳回原因。漏映射会落到 Mock，用户永远看不到自己被驳回的理由
    return useV1(config, path, path, 'plain', params)
  } else if (path === '/audit/tasks' && method === 'GET') {
    // 我的申请（闲置/认证/举报统一审批单）
    return useV1(config, path, path, 'plain', params)
  } else {
    // 后端还有一组 /api/v1 的业务接口，路径和前端基本一致。
    if (path === '/wallet' && method === 'GET') {
      return useV1(config, path, path, 'wallet')
    }
    /**
     * 钱包充值。这条以前没映射，POST 会落到前端 Mock：
     * Mock 拿 localStorage 里的假支付密码校验，真账号输对 111111 也必然 5003「支付密码错误」。
     */
    if (path === '/wallet/recharges' && method === 'POST') {
      return useV1(config, '/wallet/recharges', path, 'plain')
    }
    // 支付记录 / 支付前查询：后端都有同名接口，漏映射会让钱包「支付记录」显示 Mock 假数据
    if (path === '/payments' && (method === 'GET' || method === 'POST')) {
      return useV1(config, path, path, 'plain', params)
    }
    if (/^\/payments\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/transfers' && (method === 'GET' || method === 'POST')) {
      return useV1(config, path, path, 'transfers')
    }
    if (/^\/transfers\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'transfer-detail')
    }
    if (/^\/transfers\/[^/]+\/(receipt|cancellation)$/.test(path) && method === 'POST') {
      return useV1(config, path, path, 'transfer-action')
    }
    if (path === '/sessions' && method === 'GET') {
      return useV1(config, path, path, 'sessions')
    }
    // 二手「聊一聊」：POST /api/v1/sessions 会复用/新建两人单聊。
    // 这条以前也没映射，请求被前端 Mock 接走，页面只能提示"真实后端暂不支持从商品发起会话"。
    if (path === '/sessions' && method === 'POST') {
      return useV1(config, path, path, 'session-create')
    }
    // 我的搭子：GET /api/v1/matches。之前漏映射 → 好友列表和消息列表拿到的是 Mock 的
    // 演示搭子（周舟等），真实搭子反倒被当成"陌生人"。
    if (path === '/matches' && method === 'GET') {
      return useV1(config, path, path, 'matches-list', params)
    }
    // 删除搭子：DELETE /api/v1/matches/{peerId}。漏映射时 DELETE 落到 Mock，
    // 真后端 match 行还在 → "删了好友还是好友、还能进私聊"。
    if (/^\/matches\/[^/]+$/.test(path) && method === 'DELETE') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/sessions\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'session-detail')
    }
    /**
     * 群聊管理：建群 / 拉人 / 踢人 / 改群名 / 退群 / 解散。
     * 这一组以前全都没映射，请求被前端 Mock 接走：建群拿到的是 Mock 的假会话号，
     * 真群聊里点「邀请搭子进群」又被 Mock 判成「会话不存在」——加了好友却拉不进群。
     * 后端路径与前端一致，逐个显式映射，避免落到 Mock。
     */
    if (path === '/sessions/groups' && method === 'POST') {
      return useV1(config, path, path, 'session-create')
    }
    if (/^\/sessions\/[^/]+\/members$/.test(path) && method === 'POST') {
      return useV1(config, path, path, 'group-member-change')
    }
    if (/^\/sessions\/[^/]+\/members\/[^/]+$/.test(path) && method === 'DELETE') {
      return useV1(config, path, path, 'group-member-change')
    }
    if (/^\/sessions\/[^/]+\/quit$/.test(path) && method === 'POST') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/sessions\/[^/]+$/.test(path) && method === 'PUT') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/sessions\/[^/]+$/.test(path) && method === 'DELETE') {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/messages' && (method === 'GET' || method === 'POST')) {
      return useV1(config, path, path, 'messages')
    }
    if (/^\/messages\/[^/]+\/recall$/.test(path) && method === 'PATCH') {
      return useV1(config, path, path, 'message-action')
    }
    if (/^\/users\/[^/]+\/homepage$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    // 名片：GET /api/v1/users/{id}/card。这条以前没有映射，请求会落到前端 Mock，
    // 而 Mock 的 peers 里没有真实用户 → 一律 1004「无权访问该资源」，
    // 弹窗就误报成"查看名片需要 L2 实名认证"（本人明明已是 L3）。
    if (/^\/users\/[^/]+\/card$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'user-card')
    }
    if (/^\/cards\/[^/]+\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'card')
    }
    if (path === '/blacklists' && method === 'POST') {
      return useV1(config, path, path, 'blacklist')
    }
    if (/^\/blacklists\/[^/]+$/.test(path) && method === 'DELETE') {
      return useV1(config, path, path, 'blacklist')
    }

    // 以下接口后端已经实现，路径和前端一致；前端暂时没有页面，先做通 API 层。
    if (path === '/feeds' && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/posts(?:[\/].*)?$/.test(path) && ['GET', 'POST', 'DELETE'].includes(method)) {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/users\/[^/]+\/follows$/.test(path) && (method === 'POST' || method === 'DELETE')) {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/homepages/config' && method === 'PUT') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/splits\/[^/]+(?:[\/].*)?$/.test(path)) {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/orders\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/value-added-orders' && method === 'POST') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/goods-orders\/[^/]+\/confirm$/.test(path) && method === 'PATCH') {
      return useV1(config, path, path, 'goods-order-confirm')
    }

    // 会员：后端 GET /membership 本身就返回「我的状态 + 套餐」，不要再拆去 /member-packages。
    // 旧映射只拿到套餐、status 恒为 0，付完款刷新仍显示「未开通」。
    if (path === '/membership' && method === 'GET') {
      return useV1(config, '/membership', path, 'membership')
    }
    if (path === '/membership/orders' && method === 'GET') {
      return useV1(config, path, path, 'plain', params)
    }
    /**
     * 会员下单必须原样带上 payPassword：后端 POST /membership/orders 会当场校验密码并扣款生效。
     * 旧实现改写成 /member-orders 的 {packageId, durationMonth}，支付密码被整个丢掉，
     * 于是「输对了密码也只是建了一张待支付单」——会员页却弹了开通成功，用户看到的就是支付失败。
     */
    if (path === '/membership/orders' && method === 'POST') {
      return useV1(config, '/membership/orders', path, 'membership-order')
    }

    /**
     * 二手：api/secondhand.js 早已改用后端真实路径（/goods、/goods-orders），
     * 但这里以前只认 Mock 时代的 /secondhand/*，于是发布/下单/下架/订单列表全部落到前端 Mock。
     * Mock 里的用户是本地假用户（authLevel 恒为 1），已实名用户点发布必然收到 1003
     * 「认证等级不足」——这就是「实名通过了还要求重新认证」的根因。
     *
     * 响应统一用 plain：后端状态码 → 页面状态码的映射、雪花 ID 字符串化、时间格式化
     * 都由 api/secondhand.js 负责；这里若再转一次会双重映射（后端 0 在售被转成 1，
     * secondhand 再按 1 转成 2 已售出）。
     */
    if (path === '/goods' && method === 'GET') {
      const nextParams = { size: Number(params.size || 10) }
      if (params.cursor) nextParams.cursor = params.cursor
      if (params.category) nextParams.category = params.category
      if (params.cityCode) nextParams.cityCode = params.cityCode
      if (params.keyword) nextParams.keyword = params.keyword
      if (params.sort) nextParams.sort = params.sort
      // 后端 GET /goods 支持 mine=1（只看自己发布的），不再需要退回 Mock
      if (params.mine) nextParams.mine = 1
      return useV1(config, '/goods', path, 'plain', nextParams)
    }
    if (path === '/goods-orders' && method === 'GET') {
      const nextParams = { role: Number(params.role) === 2 ? 2 : 1, size: Number(params.size || 10) }
      if (params.cursor) nextParams.cursor = params.cursor
      // 待发货/待收货筛选交给后端，前端只负责展示
      if (params.status !== undefined && params.status !== null && params.status !== '') {
        nextParams.status = Number(params.status)
      }
      return useV1(config, '/goods-orders', path, 'plain', nextParams)
    }
    // 物流进度 / 待发货数量：必须走后端真实接口，否则会落到 Mock 的空数组
    if (/^\/goods-orders\/[^/]+\/tracks$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/goods-orders/to-ship/count' && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/goods\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, path, path, 'plain')
    }
    if (path === '/goods' && method === 'POST') {
      return useV1(config, '/goods', path, 'plain')
    }
    // 被驳回的闲置修改后重提：PUT /api/v1/goods/{id}
    if (/^\/goods\/[^/]+$/.test(path) && method === 'PUT') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/goods\/[^/]+\/off$/.test(path) && method === 'PATCH') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/goods\/[^/]+\/orders$/.test(path) && method === 'POST') {
      return useV1(config, path, path, 'plain')
    }
    if (/^\/goods-orders\/[^/]+\/(shipping|receipt|cancellation)$/.test(path) && method === 'POST') {
      return useV1(config, path, path, 'plain')
    }
    return false
  }

  config.url = url
  config.params = params
  /**
   * C 端接口（认证 + 全部 mate 业务）都挂在 /api/v1/**。
   * 历史实现把非认证请求统一拼 REAL_BASE(/app-api/mate)，但后端没有这一组地址：
   * 登录被鉴权过滤器拦成 401，广场 /demands、附近 /nearby/users 等直接 404「请求地址不存在」。
   * 现在统一走 V1，路径本身与后端一致，不再做多余改写。
   */
  config.baseURL = V1_BASE
  config.__hybridReal = true
  config.__hybridOriginalPath = path
  config.__hybridPageNo = params.pageNo
  return true
}

/**
 * 把后端返回的数据改成页面现在使用的结构。
 * 只处理后端真实响应，Mock 响应原样不动。
 */
export function adaptHybridResponse(response) {
  if (response?.config?.__hybridReal) {
    return adaptMateResponse(response)
  }
  if (response?.config?.__hybridV1) {
    return adaptV1Response(response)
  }
  return response
}

function adaptMateResponse(response) {
  const body = response.data
  if (!body || typeof body !== 'object' || !('data' in body)) return response

  const method = String(response.config.method || 'get').toUpperCase()
  const path = response.config.__hybridOriginalPath || ''
  const data = body.data

  if (path === '/demands' && method === 'GET') {
    const list = Array.isArray(data?.list) ? data.list.map(normalizeDemand) : []
    const pageNo = Number(response.config.__hybridPageNo || 1)
    const pageSize = Number(response.config.params?.pageSize || 10)
    const total = Number(data?.total || 0)
    const hasMore = pageNo * pageSize < total
    body.data = {
      list,
      total,
      nextCursor: hasMore ? String(pageNo + 1) : '',
      hasMore
    }
  } else if (path === '/demands/joinable' && method === 'GET') {
    const list = Array.isArray(data?.list) ? data.list.map(normalizeDemand) : []
    body.data = {
      list,
      total: Number(data?.total ?? list.length),
      nextCursor: data?.nextCursor || '',
      hasMore: Boolean(data?.hasMore)
    }
  } else if (/^\/demands\/[^/]+$/.test(path) && method === 'GET') {
    // 后端返回 { demand, signupStatus }；老版本/异常时兼容裸需求对象
    const payload = data && data.demand ? data : { demand: data, signupStatus: null }
    body.data = { demand: normalizeDemand(payload.demand), signupStatus: payload.signupStatus ?? null }
  } else if (path === '/demands' && method === 'POST') {
    body.data = { demandId: String(data), status: 1 }
  } else if (/^\/demands\/[^/]+\/signups$/.test(path) && method === 'GET') {
    const list = Array.isArray(data) ? data : []
    body.data = { list, total: list.length, nextCursor: '', hasMore: false }
  } else if (path === '/nearby/users' && method === 'GET') {
    const list = (Array.isArray(data) ? data : data?.list || []).map(normalizeNearby)
    body.data = { list, total: list.length, nextCursor: '', hasMore: false }
  } else if (path === '/auth/sms-codes' && method === 'POST') {
    body.data = { sent: true }
  } else if (path === '/auth/verifications' && method === 'POST') {
    // 提交认证后是待审批（3），不再伪装成"已通过"——页面据此展示「审批中」
    body.data = { recordId: String(data), verifyResult: 3, authLevel: 0 }
  } else if (path === '/users/profile' && method === 'GET') {
    body.data = { ...(data || {}), benefits: data?.benefits || {} }
  }

  return response
}

function adaptV1Response(response) {
  const body = response.data
  if (!body || typeof body !== 'object' || !('data' in body)) return response

  const type = response.config.__hybridV1Type
  const data = body.data

  if (type === 'demand-list' && data) {
    body.data = { ...data, list: Array.isArray(data.list) ? data.list.map(normalizeDemand) : [] }
  } else if (type === 'demand-detail' && data) {
    // { demand, signupStatus }：报名状态跟着详情一起回，前端不必再拉报名列表（非参与者会 1004）
    const payload = data.demand ? data : { demand: data, signupStatus: null }
    body.data = { demand: normalizeDemand(payload.demand), signupStatus: payload.signupStatus ?? null }
  } else if (type === 'demand-create') {
    body.data = { demandId: String(data), status: 1 }
  } else if (type === 'demand-signups') {
    const signups = Array.isArray(data) ? data : []
    body.data = { list: signups, total: signups.length, nextCursor: '', hasMore: false }
  } else if (type === 'nearby-list' && data) {
    const list = (Array.isArray(data.list) ? data.list : []).map(normalizeNearby)
    body.data = { ...data, list, total: list.length }
  } else if (type === 'user-card' && data) {
    body.data = normalizeUserCard(data)
  } else if (type === 'wallet' && data) {
    body.data = {
      ...data,
      available: Number(data.available || 0),
      frozen: Number(data.frozen || 0),
      remainQuota: Number(data.remainQuota || 0)
    }
  } else if (type === 'transfers' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeTransfer) }
  } else if (type === 'transfer-detail' && data?.transfer) {
    body.data = { ...data, transfer: normalizeTransfer(data.transfer) }
  } else if (type === 'session-create' && data) {
    body.data = { ...data, sessionId: wiseId(data.sessionId) }
  } else if (type === 'sessions' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeSession) }
  } else if (type === 'matches-list' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeMatch) }
  } else if (type === 'session-detail' && data?.session) {
    // 群成员也统一成字符串 ID：19 位雪花号在前端做 === 比较时不能是数字
    const members = Array.isArray(data.members)
      ? data.members.map((member) => ({ ...member, userId: wiseId(member.userId) }))
      : []
    body.data = { ...data, session: normalizeSession(data.session), members }
  } else if (type === 'group-member-change' && data) {
    body.data = { ...data, sessionId: wiseId(data.sessionId) }
  } else if (type === 'messages' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeMessage) }
  } else if (type === 'goods-order-confirm') {
    body.data = {
      status: Number(data) === 1 ? 4 : 2,
      rawStatus: data,
      offline: true
    }
  } else if (type === 'membership' && data) {
    body.data = {
      status: Number(data.status || 0),
      planId: data.planId || '',
      planName: data.planName || '',
      expireAt: toDateTime(data.expireAt) || '',
      hasPayPassword: Boolean(data.hasPayPassword),
      totalSaved: data.totalSaved || '0.00',
      packages: Array.isArray(data.packages) ? data.packages : []
    }
  } else if (type === 'membership-order' && data) {
    body.data = {
      ...data,
      amount: Number(data.amount || 0),
      // 后端带了支付密码才会返回 2（已生效），0 说明只是建单
      status: Number(data.status || 0)
    }
  }

  return response
}
