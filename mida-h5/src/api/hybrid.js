const V1_BASE = import.meta.env.VITE_V1_BASE || '/api/v1'
const CITY_DEFAULT = {
  cityCode: '513401',
  longitude: 102.2644,
  latitude: 27.8943,
  radius: 3000
}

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

function normalizeGoodsStatus(status) {
  // 后端：0 在售 / 1 锁定 / 2 完成 / 3 下架
  // 页面：1 在售 / 2 已售出 / 3 已下架
  const value = Number(status)
  if (value === 0) return 1
  if (value === 1 || value === 2) return 2
  if (value === 3) return 3
  return value
}

function normalizeGoods(item) {
  if (!item || typeof item !== 'object') return item
  const images = Array.isArray(item.images) ? item.images : []
  return {
    ...item,
    itemId: String(item.goodsId),
    goodsId: String(item.goodsId),
    sellerId: String(item.sellerId),
    imageUrl: images[0] || item.imageUrl || '',
    images,
    condition: item.condition || '二手',
    cityCode: item.cityCode || CITY_DEFAULT.cityCode,
    viewCount: Number(item.viewCount || 0),
    status: normalizeGoodsStatus(item.status),
    createdAt: toDateTime(item.createTime || item.createdAt)
  }
}

function normalizeGoodsOrder(item) {
  if (!item || typeof item !== 'object') return item
  // 后端二手是“下单锁货 → 线下确认完成”，没有支付/发货环节。
  // 这里映射成页面的展示状态，避免出现无法执行的支付、发货按钮。
  const status = Number(item.status)
  const uiStatus = status === 0 ? 2 : status === 1 ? 4 : 5
  return {
    ...item,
    orderId: String(item.orderId),
    itemId: String(item.goodsId),
    goodsId: String(item.goodsId),
    buyerId: String(item.buyerId),
    sellerId: String(item.sellerId),
    itemTitle: `闲置 #${item.goodsId}`,
    buyerName: '买家',
    sellerName: '卖家',
    status: uiStatus,
    offline: true,
    createdAt: toDateTime(item.createTime || item.createdAt)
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

const MEMBER_PLAN_MAP = {
  monthly: { packageId: 1, months: 1 },
  quarterly: { packageId: 2, months: 3 },
  annual: { packageId: 3, months: 12 },
  '1': { packageId: 1, months: 1 },
  '2': { packageId: 2, months: 3 },
  '3': { packageId: 3, months: 12 }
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
    path === '/auth/verifications'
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
  } else {
    // 后端还有一组 /api/v1 的业务接口，路径和前端基本一致。
    if (path === '/wallet' && method === 'GET') {
      return useV1(config, path, path, 'wallet')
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

    // 会员：后端只有套餐和下单，没有“我的会员状态/订单列表”接口。
    if (path === '/membership' && method === 'GET') {
      return useV1(config, '/member-packages', path, 'membership-packages')
    }
    if (path === '/membership/orders' && method === 'POST') {
      const payload = typeof config.data === 'string' ? JSON.parse(config.data) : { ...(config.data || {}) }
      const plan = MEMBER_PLAN_MAP[String(payload.planId || '')] || MEMBER_PLAN_MAP['2']
      config.data = { packageId: plan.packageId, durationMonth: plan.months }
      return useV1(config, '/member-orders', path, 'membership-order')
    }

    // 二手：后端是 /goods，且状态码与页面不同。
    if (path === '/secondhand/items' && method === 'GET') {
      if (params.mine) return false // 后端没有“只看我发布的”筛选
      const nextParams = { size: Number(params.size || 10) }
      if (params.category) nextParams.category = params.category
      if (params.cursor) nextParams.cursor = params.cursor
      return useV1(config, '/goods', path, 'goods-list', nextParams)
    }
    if (/^\/secondhand\/items\/[^/]+$/.test(path) && method === 'GET') {
      return useV1(config, `/goods/${path.split('/')[3]}`, path, 'goods-detail')
    }
    if (path === '/secondhand/items' && method === 'POST') {
      const payload = typeof config.data === 'string' ? JSON.parse(config.data) : { ...(config.data || {}) }
      const images = payload.imageUrl ? [payload.imageUrl] : []
      config.data = {
        title: payload.title,
        category: payload.category,
        price: Number(payload.price),
        description: payload.description || '',
        images
      }
      return useV1(config, '/goods', path, 'goods-publish')
    }
    if (/^\/secondhand\/items\/[^/]+$/.test(path) && method === 'PATCH') {
      const payload = typeof config.data === 'string' ? JSON.parse(config.data) : { ...(config.data || {}) }
      if (Number(payload.status) === 3) {
        return useV1(config, `/goods/${path.split('/')[3]}/off`, path, 'goods-off')
      }
      return false // 后端没有重新上架接口
    }
    if (path === '/secondhand/orders' && method === 'POST') {
      const payload = typeof config.data === 'string' ? JSON.parse(config.data) : { ...(config.data || {}) }
      config.data = undefined
      return useV1(config, `/goods/${payload.itemId}/orders`, path, 'goods-order-create')
    }
    if (path === '/secondhand/orders' && method === 'GET') {
      const role = params.role === 'seller' ? 2 : 1
      const nextParams = { role, size: Number(params.size || 10) }
      if (params.cursor) nextParams.cursor = params.cursor
      return useV1(config, '/goods-orders', path, 'goods-orders', nextParams)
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
  } else if (/^\/demands\/[^/]+$/.test(path) && method === 'GET') {
    body.data = { demand: normalizeDemand(data), signupStatus: null }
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
    body.data = { recordId: String(data), verifyResult: 1, authLevel: 0 }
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
    // 后端 GET /demands/{id} 只返回需求本体，报名状态由 /progress 单独取
    body.data = { demand: normalizeDemand(data), signupStatus: null }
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
    body.data = { ...data, session: normalizeSession(data.session) }
  } else if (type === 'messages' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeMessage) }
  } else if (type === 'goods-list' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeGoods) }
  } else if (type === 'goods-detail' && data?.goods) {
    body.data = {
      item: normalizeGoods(data.goods),
      seller: data.seller
        ? {
            ...data.seller,
            userId: String(data.seller.userId),
            creditScore: 600,
            schoolName: data.seller.schoolName || ''
          }
        : null
    }
  } else if (type === 'goods-publish' && data) {
    body.data = { itemId: String(data.goodsId), goodsId: String(data.goodsId), status: normalizeGoodsStatus(data.status) }
  } else if (type === 'goods-off' && data) {
    body.data = { status: normalizeGoodsStatus(data) }
  } else if (type === 'goods-order-create' && data) {
    body.data = {
      order: {
        orderNo: data.orderNo,
        status: 2,
        rawStatus: data.status,
        offline: true
      },
      orderNo: data.orderNo
    }
  } else if (type === 'goods-orders' && data?.list) {
    body.data = { ...data, list: data.list.map(normalizeGoodsOrder) }
  } else if (type === 'goods-order-confirm') {
    body.data = {
      status: Number(data) === 1 ? 4 : 2,
      rawStatus: data,
      offline: true
    }
  } else if (type === 'membership-packages') {
    const packages = Array.isArray(data) ? data : []
    body.data = {
      status: 0,
      planId: '',
      planName: '',
      expireAt: '',
      totalSaved: '0.00',
      packages
    }
  }

  return response
}
