import { buildCard, loadState, saveState, timeOffset } from './state'
import { MEMBER_PLANS } from '@/constants/membership'

const ok = (data) => ({ code: 0, data, msg: '' })
const fail = (code, msg) => ({ code, data: null, msg })

function parseTime(value) {
  if (!value) return null
  const date = new Date(String(value).replace(/-/g, '/'))
  return Number.isNaN(date.getTime()) ? null : date
}

function formatTime(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function refreshMembershipStatus(state) {
  const member = state.membership
  if (!member || Number(member.status) !== 1) return false
  const expire = parseTime(member.expireAt)
  if (expire && expire.getTime() > Date.now()) return false
  member.status = 2
  return true
}

function sellerInfo(state, userId) {
  if (String(userId) === String(state.user.userId)) {
    return {
      userId: state.user.userId,
      nickname: state.user.nickname,
      avatarUrl: state.user.avatarUrl || '',
      authLevel: state.user.authLevel,
      creditScore: state.user.creditScore,
      schoolName: '西昌学院'
    }
  }
  const peer = state.peers.find((item) => String(item.userId) === String(userId))
  if (!peer) return null
  return {
    userId: peer.userId,
    nickname: peer.nickname,
    avatarUrl: peer.avatarUrl || '',
    authLevel: peer.authLevel,
    creditScore: peer.creditScore,
    schoolName: '西昌学院'
  }
}

function nextSessionId(state) {
  const max = state.sessions.reduce((value, item) => Math.max(value, Number(item.sessionId) || 0), 3000)
  return String(max + 1)
}

/**
 * 转账落到哪个会话：优先用请求带的 sessionId（聊天页内转账），
 * 否则退回与该收款方的单聊，实在没有就新建一条——
 * 对齐后端 TransferMessageNotifier.resolveSession 的 getOrCreateSingleSession 回落。
 */
function resolveTransferSession(state, payeeId, sessionId) {
  const wanted = sessionId ? String(sessionId) : ''
  if (wanted) {
    const hit = state.sessions.find((item) => String(item.sessionId) === wanted)
    if (hit) return hit
  }
  const peerId = String(payeeId || '')
  const single = state.sessions.find((item) => Number(item.type) === 1
    && (String(item.peerId) === peerId || String(item.target?.userId) === peerId))
  if (single) return single
  const peer = (state.peers || []).find((item) => String(item.userId) === peerId)
  const created = {
    sessionId: nextSessionId(state),
    type: 1,
    memberCount: 2,
    unreadCount: 0,
    title: peer?.nickname || peerId,
    peerId,
    peerNickname: peer?.nickname || peerId,
    target: { userId: peerId, nickname: peer?.nickname || peerId, avatarUrl: peer?.avatarUrl || '' },
    lastMessage: null,
    updatedAt: timeOffset(0)
  }
  state.sessions.unshift(created)
  state.messages[String(created.sessionId)] = []
  return created
}

// ---------------- 主页 / 动态 ----------------
// 契约里 HomepageVO 只有基础字段，这里额外带几个前端会用到的扩展字段，
// 真实后端没有时前端一律 v-if 降级，不会报错。
const SCHOOL_NAMES = { 10623: '西昌学院', 10626: '四川大学' }

function findUser(state, userId) {
  if (String(userId) === String(state.user.userId)) return state.user
  return (state.peers || []).find((item) => String(item.userId) === String(userId)) || null
}

function schoolNameOf(user) {
  return SCHOOL_NAMES[Number(user?.schoolId)] || '西昌学院'
}

function followingList(state, userId) {
  return (state.follows || []).filter((item) => String(item.userId) === String(userId))
}

function followerList(state, userId) {
  return (state.follows || []).filter((item) => String(item.targetId) === String(userId))
}

function isFollowing(state, fromId, toId) {
  return (state.follows || []).some(
    (item) => String(item.userId) === String(fromId) && String(item.targetId) === String(toId)
  )
}

/** 动态补上作者信息，前端 PostCard 直接吃 nickname/avatarUrl */
function postVO(state, post) {
  const author = findUser(state, post.userId) || {}
  return {
    ...post,
    nickname: post.nickname || author.nickname || `用户 ${post.userId}`,
    avatarUrl: post.avatarUrl || author.avatarUrl || '',
    authLevel: Number(author.authLevel || 1)
  }
}

function postsOf(state, userId) {
  return (state.posts || [])
    .filter((item) => String(item.userId) === String(userId))
    .slice()
    .sort((a, b) => String(b.createTime).localeCompare(String(a.createTime)))
    .map((item) => postVO(state, item))
}

function homepageVO(state, userId) {
  const user = findUser(state, userId)
  if (!user) return null
  const config = (state.homepageConfigs || {})[String(userId)] || {}
  const posts = postsOf(state, userId)
  const goods = (state.secondhandItems || [])
    .filter((item) => String(item.sellerId) === String(userId))
    .slice()
    .sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)))
  const followers = followerList(state, userId).length
  const likesReceived = posts.reduce((sum, item) => sum + Number(item.likeCount || 0), 0)
  // 常出没的活动类型，按动态 + 需求统计出来，比让用户手填标签更真实
  const activityTags = {}
  posts.forEach((item) => {
    if (item.topic) activityTags[item.topic] = (activityTags[item.topic] || 0) + 1
  })
  ;(state.demands || [])
    .filter((item) => String(item.publisherId) === String(userId))
    .forEach((item) => {
      if (item.activityType) activityTags[item.activityType] = (activityTags[item.activityType] || 0) + 1
    })
  const tags = Array.isArray(config.tags) && config.tags.length
    ? config.tags
    : Object.keys(activityTags).sort((a, b) => activityTags[b] - activityTags[a]).slice(0, 4)

  return {
    userId: user.userId,
    nickname: user.nickname,
    avatarUrl: user.avatarUrl || '',
    authLevel: Number(user.authLevel || 1),
    schoolId: Number(user.schoolId || 10623),
    schoolName: schoolNameOf(user),
    creditScore: Number(user.creditScore || 600),
    signature: config.signature ?? user.signature ?? '',
    followingCount: followingList(state, userId).length,
    followerCount: followers,
    following: isFollowing(state, state.user.userId, userId),
    // 搭子 = 互相关注：从「关注了 TA」的人里挑出「TA 也关注回去」的
    friendCount: (state.follows || []).filter(
      (row) => String(row.targetId) === String(userId)
        && isFollowing(state, userId, row.userId)
    ).length,
    likesReceived,
    visitCount: 12 + posts.length * 3 + goods.length * 2,
    joinedAt: user.joinedAt || '',
    lastActiveAt: posts[0]?.createTime || timeOffset(-120),
    tags,
    config: {
      coverKey: config.coverKey || 'theme:sunset',
      signature: config.signature ?? user.signature ?? '',
      modulesJson: config.modulesJson || { modules: ['posts', 'goods'], order: ['posts', 'goods'] },
      tags
    },
    posts,
    goods
  }
}


const FALLBACK_MATCHES = [
  { matchId: '8001', userId: '2001', nickname: '林一', sessionId: '3001', createdAt: timeOffset(-43200) },
  { matchId: '8002', userId: '2002', nickname: '周舟', sessionId: '', createdAt: timeOffset(-1800) }
]

function paginate(items, params = {}) {
  const size = Number(params.size || 10)
  const start = params.cursor ? Number(params.cursor) : 0
  const end = start + size
  const list = items.slice(start, end)
  return {
    list,
    nextCursor: end < items.length ? String(end) : '',
    hasMore: end < items.length
  }
}

// 前端二手接口已改成后端定义的 /goods，页面只认这套结构；
// mock 内部仍沿用 /secondhand/* 的种子与状态机，在这里做一次字段翻译。
const GOODS_STATUS = { 1: 0, 2: 1, 3: 3 }
const ORDER_TO_BACKEND = { 1: 0, 2: 1, 3: 5, 4: 2, 5: 3 }

function toGoodsVO(item) {
  return {
    goodsId: item.itemId,
    sellerId: item.sellerId,
    title: item.title,
    category: item.category,
    price: Number(item.price || 0),
    originalPrice: Number(item.originalPrice || 0) || null,
    condition: item.condition,
    cityCode: item.cityCode || '',
    description: item.description || '',
    images: item.imageUrl ? [item.imageUrl] : [],
    status: GOODS_STATUS[Number(item.status)] ?? 0,
    viewCount: Number(item.viewCount || 0),
    createTime: item.createdAt
  }
}

function toOrderVO(order) {
  return {
    orderId: order.orderNo,
    orderNo: order.orderNo,
    goodsId: order.itemId,
    itemTitle: order.itemTitle,
    buyerId: order.buyerId,
    sellerId: order.sellerId,
    amount: Number(order.amount || 0),
    status: ORDER_TO_BACKEND[Number(order.status)] ?? 0,
    payDeadline: '',
    paidAt: order.paidAt || '',
    createTime: order.createdAt
  }
}

function needLevel(state, level) {
  return Number(state.user.authLevel) >= level ? null : fail(1003, '认证等级不足')
}

/* ---------------- 支付密码：与后端 AuthServiceImpl 的冻结策略保持一致 ---------------- */
const PAY_FAIL_LIMIT = 5
const PAY_FREEZE_MS = 60 * 60 * 1000
const PAY_PASSWORD_PATTERN = /^\d{6}$/

function payFreezeSeconds(state) {
  const until = Number(state.user.payFreezeUntil || 0)
  if (!until || until <= Date.now()) return 0
  return Math.ceil((until - Date.now()) / 1000)
}

function payPasswordState(state) {
  const failCount = Number(state.user.payFailCount || 0)
  const freezeSeconds = payFreezeSeconds(state)
  return {
    set: Boolean(state.user.payPassword),
    frozen: freezeSeconds > 0,
    freezeSeconds,
    failCount,
    remainAttempts: Math.max(0, PAY_FAIL_LIMIT - failCount)
  }
}

/**
 * 校验支付密码。通过返回 null，不通过返回错误信封（调用方直接 return）。
 * 顺序与后端一致：先看冻结，再看是否设置过，最后比对密码。
 */
function verifyPayPassword(state, raw) {
  const freezeSeconds = payFreezeSeconds(state)
  const stored = String(state.user.payPassword || '')
  if (freezeSeconds > 0) return fail(5006, '支付密码连续错误 5 次，支付功能已冻结 1 小时')
  if (!stored) return fail(5002, '请先设置支付密码')
  if (String(raw || '') !== stored) {
    const fails = Number(state.user.payFailCount || 0) + 1
    if (fails >= PAY_FAIL_LIMIT) {
      state.user.payFailCount = 0
      state.user.payFreezeUntil = Date.now() + PAY_FREEZE_MS
      saveState(state)
      return fail(5006, '支付密码连续错误 5 次，支付功能已冻结 1 小时')
    }
    state.user.payFailCount = fails
    saveState(state)
    return fail(5003, `支付密码不正确，还可以重试 ${PAY_FAIL_LIMIT - fails} 次`)
  }
  // 输对一次即清零，避免"前几天错几次"把今天的正确密码也拖进冻结
  state.user.payFailCount = 0
  return null
}

function currentSignup(state, demandId) {
  const rows = state.signups[demandId] || []
  return rows.find((item) => String(item.userId) === String(state.user.userId)) || null
}

export function handleMock(config) {
  const method = String(config.method || 'get').toUpperCase()
  const url = String(config.url || '').split('?')[0]
  const params = config.params || {}
  let body = config.data
  if (typeof body === 'string' && body) {
    try {
      body = JSON.parse(body)
    } catch (e) {
      body = {}
    }
  }
  body = body || {}

  const state = loadState()
  const commit = () => saveState(state)

  if (method === 'POST' && url === '/auth/sms-codes') {
    return ok({ sent: true })
  }

  if (method === 'POST' && url === '/auth/registrations') {
    if (body.nickname) state.user.nickname = String(body.nickname).slice(0, 32)
    commit()
    return ok({ userId: state.user.userId, authLevel: 1 })
  }

  if (method === 'POST' && url === '/auth/sessions') {
    return ok({
      accessToken: `mock-access-${Date.now()}`,
      refreshToken: `mock-refresh-${Date.now()}`,
      userId: state.user.userId
    })
  }

  if (method === 'POST' && url === '/auth/sessions/refresh') {
    return ok({ accessToken: `mock-access-${Date.now()}` })
  }

  const maskName = (name) => (name ? name[0] + '*'.repeat(Math.max(0, name.length - 1)) : null)
  const maskId = (id) => {
    if (!id) return null
    return id.length <= 10
      ? id[0] + '*'.repeat(Math.max(0, id.length - 1))
      : id.slice(0, 6) + '*'.repeat(id.length - 10) + id.slice(-4)
  }
  const myVerifications = () => (state.verifications = state.verifications || [])

  if (method === 'POST' && url === '/auth/verifications') {
    const records = myVerifications()
    if (Number(body.authType) === 2) {
      const record = {
        recordId: `VR${Date.now()}`,
        authType: 2,
        authLevel: 3,
        reportNo: body.reportNo,
        verifyResult: 3,
        createTime: timeOffset(0)
      }
      records.unshift(record)
      commit()
      return ok(record)
    }
    const passed = records.find((item) => item.authType === 1 && item.verifyResult === 1)
    const pending = records.find((item) => item.authType === 1 && item.verifyResult === 3)
    const record = {
      recordId: `VR${Date.now()}`,
      authType: 1,
      authLevel: 2,
      realNameMask: maskName(body.realName),
      idCardMask: maskId(body.idCard),
      verifyResult: 1,
      createTime: timeOffset(0)
    }
    // 已实名后再提交：同证件号幂等返回，换证件号进人工审核（和真实后端一致）
    if (passed && passed.idCardMask === record.idCardMask) {
      return ok({ recordId: passed.recordId })
    }
    if (passed) {
      if (pending) return fail(1001011, '实名变更正在审核中，请等待审核结果')
      record.verifyResult = 3
      records.unshift(record)
      commit()
      return ok(record)
    }
    records.unshift(record)
    state.user.authLevel = 2
    state.verification = record
    commit()
    return ok(record)
  }

  if (method === 'GET' && url === '/auth/verifications') {
    const records = myVerifications()
    const size = Math.max(1, Math.min(Number(params.size) || 10, 50))
    const start = Number(params.cursor) || 0
    const page = records.slice(start, start + size)
    const hasMore = start + size < records.length
    return ok({ list: page, nextCursor: hasMore ? String(start + size) : null, hasMore })
  }

  if (method === 'GET' && url === '/auth/identity') {
    const records = myVerifications()
    const passed = records.find((item) => item.authType === 1 && item.verifyResult === 1)
    const pending = records.find((item) => item.authType === 1 && item.verifyResult === 3)
    return ok({
      verified: Boolean(passed),
      realNameMask: passed?.realNameMask || null,
      idCardMask: passed?.idCardMask || null,
      recordId: passed?.recordId || null,
      verifiedAt: passed?.createTime || null,
      expireAt: null,
      pendingChange: Boolean(pending),
      pendingRecordId: pending?.recordId || null
    })
  }

  // 登录密码状态：Mock 里同样要"设置完能查到已设置"
  if (method === 'GET' && url === '/auth/password') {
    return ok({
      set: Boolean(state.user.password),
      frozen: false,
      freezeSeconds: 0,
      failCount: 0,
      remainAttempts: 5
    })
  }

  if (method === 'PUT' && url === '/auth/password') {
    const next = String(body.newPassword || '')
    if (next.length < 6 || next.length > 32) return fail(1001, '登录密码长度需为 6-32 位')
    if (/^\d+$/.test(next)) return fail(1001, '登录密码不能是纯数字')
    if (state.user.password && String(body.oldPassword || '') !== state.user.password) {
      return fail(1001009, '原登录密码不正确')
    }
    state.user.password = next
    commit()
    return ok(true)
  }

  // 支付密码：转账/充值等入口的前置 gate 依赖这里的 set 字段
  if (method === 'GET' && url === '/auth/pay-password') {
    return ok(payPasswordState(state))
  }

  if (method === 'POST' && url === '/auth/pay-password') {
    const next = String(body.newPayPassword || '')
    if (!PAY_PASSWORD_PATTERN.test(next)) return fail(1001, '支付密码必须是 6 位数字')
    if (state.user.payPassword && String(body.oldPayPassword || '') !== state.user.payPassword) {
      return fail(5003, '原支付密码不正确')
    }
    state.user.payPassword = next
    state.user.payPasswordUpdatedAt = timeOffset(0)
    state.user.payFailCount = 0
    state.user.payFreezeUntil = 0
    commit()
    return ok(true)
  }

  const verificationMatch = url.match(/^\/auth\/verifications\/(.+)$/)
  if (method === 'GET' && verificationMatch) {
    const record = myVerifications().find((item) => String(item.recordId) === String(verificationMatch[1]))
    if (!record) return fail(1004, '认证记录不存在')
    return ok(record)
  }

  if (method === 'GET' && url === '/users/profile') {
    return ok({ ...state.user, benefits: state.user.benefits || {} })
  }

  // 信用分详情：分数取当前用户，明细走 creditLogs 游标（offset）分页
  if (method === 'GET' && url === '/users/credit') {
    const score = Number(state.user.creditScore || 0)
    const logs = Array.isArray(state.creditLogs) ? state.creditLogs : []
    const size = Math.max(1, Math.min(Number(params.size) || 20, 50))
    const start = Number(params.cursor) || 0
    const page = logs.slice(start, start + size)
    const hasMore = start + size < logs.length
    const level = score >= 700 ? '极好' : score >= 650 ? '优秀' : score >= 600 ? '良好' : score >= 500 ? '中等' : '较差'
    const levelDesc = score >= 700 ? '信用极好，交易与转账不受限制'
      : score >= 650 ? '信用优秀，可享受优先匹配'
        : score >= 600 ? '信用良好，保持按时履约可继续涨分'
          : score >= 500 ? '信用中等，注意按时完成交易'
            : '信用较差，存在违约记录，请尽快修复'
    const nextLevelScore = score < 500 ? 500 : score < 600 ? 600 : score < 650 ? 650 : score < 700 ? 700 : null
    return ok({
      score,
      level,
      levelDesc,
      nextLevelScore,
      nextLevelGap: nextLevelScore ? Math.max(0, nextLevelScore - score) : null,
      logs: page,
      nextCursor: hasMore ? String(start + size) : null,
      hasMore,
      rules: []
    })
  }

  if (method === 'PUT' && url === '/users/profile') {
    const nickname = body.nickname === undefined ? undefined : String(body.nickname).trim()
    if (nickname !== undefined && !nickname) return fail(1001, '昵称不能为空')
    if (nickname && nickname.length > 32) return fail(1001, '昵称最多 32 个字符')
    const signature = body.signature === undefined ? undefined : String(body.signature).trim()
    if (signature && signature.length > 100) return fail(1001, '签名最多 100 个字符')
    Object.assign(state.user, {
      nickname: nickname || state.user.nickname,
      avatarUrl: body.avatarUrl ?? state.user.avatarUrl,
      signature: signature ?? state.user.signature
    })
    commit()
    return ok({ updated: true })
  }

  const userCardMatch = url.match(/^\/users\/([^/]+)\/card$/)
  if (method === 'GET' && userCardMatch) {
    const peer = (state.peers || []).find((item) => String(item.userId) === String(userCardMatch[1]))
    if (!peer) return fail(1004, '用户不存在')
    return ok({
      userId: peer.userId,
      nickname: peer.nickname,
      authLevel: peer.authLevel,
      schoolName: schoolNameOf(peer),
      distance: '约 1.2km'
    })
  }

  // 个人主页：配置 + 动态 + 闲置一次给全，页面不再二次请求
  const homepageMatch = url.match(/^\/users\/([^/]+)\/homepage$/)
  if (method === 'GET' && homepageMatch) {
    const data = homepageVO(state, homepageMatch[1])
    if (!data) return fail(1004, '用户不存在')
    return ok(data)
  }

  const followMatch = url.match(/^\/users\/([^/]+)\/follows$/)
  if (followMatch && (method === 'POST' || method === 'DELETE')) {
    const targetId = String(followMatch[1])
    if (!findUser(state, targetId)) return fail(1004, '用户不存在')
    if (targetId === String(state.user.userId)) return fail(1001, '不能关注自己')
    const exists = isFollowing(state, state.user.userId, targetId)
    if (method === 'POST') {
      if (!exists) {
        state.follows.push({ userId: state.user.userId, targetId, createdAt: timeOffset(0) })
        commit()
      }
      return ok({ followed: true })
    }
    if (exists) {
      state.follows = state.follows.filter(
        (item) => !(String(item.userId) === String(state.user.userId) && String(item.targetId) === targetId)
      )
      commit()
    }
    return ok({ followed: false })
  }

  if (method === 'PUT' && url === '/homepages/config') {
    const key = String(state.user.userId)
    const current = state.homepageConfigs[key] || {}
    const next = {
      ...current,
      coverKey: body.coverKey || current.coverKey || 'theme:sunset',
      signature: body.signature === undefined ? current.signature : String(body.signature || '').slice(0, 100),
      modulesJson: body.modulesJson || current.modulesJson,
      tags: Array.isArray(body.tags) ? body.tags.slice(0, 6) : current.tags
    }
    state.homepageConfigs[key] = next
    // 签名同时写回用户资料，资料页与主页保持一份
    if (next.signature !== undefined) state.user.signature = next.signature
    commit()
    return ok(next)
  }

  // 信息流：recommend 全量、follow 只看关注、school 只看同校（mock 用同城近似）
  if (method === 'GET' && url === '/feeds') {
    const type = String(params.type || 'recommend')
    let rows = (state.posts || []).slice()
    if (type === 'follow') {
      const myFollows = new Set(followingList(state, state.user.userId).map((item) => String(item.targetId)))
      rows = rows.filter(
        (item) => myFollows.has(String(item.userId)) || String(item.userId) === String(state.user.userId)
      )
    } else if (type === 'school') {
      const myCity = String(state.user.cityCode || '513401')
      rows = rows.filter((item) => String(item.cityCode || myCity) === myCity)
    }
    rows.sort((a, b) => String(b.createTime).localeCompare(String(a.createTime)))
    return ok(paginate(rows.map((item) => postVO(state, item)), params))
  }

  if (method === 'POST' && url === '/posts') {
    const content = String(body.content || '').trim()
    if (!content) return fail(1001, '动态内容不能为空')
    const post = {
      postId: `P${Date.now()}`,
      userId: state.user.userId,
      content: content.slice(0, 500),
      images: Array.isArray(body.images) ? body.images.slice(0, 9) : [],
      topic: body.topic || '',
      cityCode: state.user.cityCode || '513401',
      likeCount: 0,
      commentCount: 0,
      liked: false,
      collected: false,
      auditStatus: 1,
      createTime: timeOffset(0)
    }
    state.posts.unshift(post)
    commit()
    return ok(postVO(state, post))
  }

  const postActionMatch = url.match(/^\/posts\/([^/]+)\/(likes|collects)$/)
  if (postActionMatch && (method === 'POST' || method === 'DELETE')) {
    const post = (state.posts || []).find((item) => String(item.postId) === String(postActionMatch[1]))
    if (!post) return fail(1004, '动态不存在')
    const isLike = postActionMatch[2] === 'likes'
    const field = isLike ? 'liked' : 'collected'
    const countField = isLike ? 'likeCount' : 'collectCount'
    post[field] = method === 'POST'
    post[countField] = Math.max(0, Number(post[countField] || 0) + (method === 'POST' ? 1 : -1))
    commit()
    return ok({ [field]: post[field], [countField]: post[countField] })
  }

  const postCommentsMatch = url.match(/^\/posts\/([^/]+)\/comments$/)
  if (postCommentsMatch && method === 'GET') {
    const postId = String(postCommentsMatch[1])
    const rows = (state.postComments?.[postId] || [])
      .slice()
      .sort((a, b) => String(a.createTime).localeCompare(String(b.createTime)))
      .map((item) => {
        const author = findUser(state, item.userId) || {}
        return {
          ...item,
          nickname: author.nickname || `用户 ${item.userId}`,
          avatarUrl: author.avatarUrl || '',
          auditStatus: 1
        }
      })
    return ok(paginate(rows, params))
  }

  if (postCommentsMatch && method === 'POST') {
    const postId = String(postCommentsMatch[1])
    const post = (state.posts || []).find((item) => String(item.postId) === postId)
    if (!post) return fail(1004, '动态不存在')
    const content = String(body.content || '').trim()
    if (!content) return fail(1001, '评论不能为空')
    state.postComments = state.postComments || {}
    const comment = {
      commentId: `C${Date.now()}`,
      postId,
      userId: state.user.userId,
      parentId: body.parentId || null,
      content: content.slice(0, 200),
      createTime: timeOffset(0)
    }
    state.postComments[postId] = [...(state.postComments[postId] || []), comment]
    post.commentCount = Number(post.commentCount || 0) + 1
    commit()
    const author = findUser(state, state.user.userId) || {}
    return ok({
      ...comment,
      nickname: author.nickname || '我',
      avatarUrl: author.avatarUrl || '',
      auditStatus: 1
    })
  }

  const postDetailMatch = url.match(/^\/posts\/([^/]+)$/)
  if (method === 'GET' && postDetailMatch) {
    const post = (state.posts || []).find((item) => String(item.postId) === String(postDetailMatch[1]))
    if (!post) return fail(1004, '动态不存在')
    return ok(postVO(state, post))
  }

  // 删除搭子：对齐后端 removeMatch —— 解除双向关注后，和这个人的单聊会话也要一起消失，
  // 否则就是"删了但列表里还在"。后端是归档(status=2)后再从列表过滤，mock 直接移除更直观。
  const removeFriendMatch = url.match(/^\/matches\/([^/]+)$/)
  if (method === 'DELETE' && removeFriendMatch) {
    const targetId = String(removeFriendMatch[1])
    const before = state.matches.length
    state.matches = state.matches.filter((item) => String(item.userId) !== targetId)
    state.follows = (state.follows || []).filter(
      (item) => !(
        (String(item.userId) === String(state.user.userId) && String(item.targetId) === targetId)
        || (String(item.userId) === targetId && String(item.targetId) === String(state.user.userId))
      )
    )
    const droppedSessionIds = state.sessions
      .filter((item) => Number(item.type) === 1
        && (String(item.peerId) === targetId || String(item.target?.userId) === targetId))
      .map((item) => String(item.sessionId))
    state.sessions = state.sessions.filter((item) => !droppedSessionIds.includes(String(item.sessionId)))
    droppedSessionIds.forEach((id) => { delete state.messages[id] })
    commit()
    return ok({ removed: state.matches.length !== before })
  }

  if (method === 'POST' && url === '/demands') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    const demand = {
      demandId: String(Date.now()).slice(-6),
      publisherId: state.user.userId,
      title: body.title,
      activityType: body.activityType,
      description: body.description || '',
      startTime: body.startTime,
      endTime: body.endTime || '',
      locationName: body.locationName,
      cityCode: body.cityCode,
      needCount: Number(body.needCount),
      joinedCount: 1,
      genderLimit: Number(body.genderLimit || 0),
      authLimit: Number(body.authLimit || 1),
      feeMode: Number(body.feeMode || 0),
      status: 1,
      createdAt: timeOffset(0)
    }
    state.demands.unshift(demand)
    commit()
    return ok({ demandId: demand.demandId, status: 1 })
  }

  if (method === 'GET' && url === '/demands') {
    const city = params.cityCode
    const type = params.activityType
    const filtered = state.demands.filter((item) => {
      if (city && String(item.cityCode) !== String(city)) return false
      if (type && item.activityType !== type) return false
      return true
    })
    return ok(paginate(filtered, params))
  }

  const signupListMatch = url.match(/^\/demands\/([^/]+)\/signups$/)
  if (signupListMatch) {
    const demandId = signupListMatch[1]
    if (method === 'GET') {
      const rows = (state.signups[demandId] || []).map((item) => ({
        ...item,
        nickname: item.userId === state.user.userId ? state.user.nickname : state.peers.find((peer) => peer.userId === item.userId)?.nickname || item.userId,
        creditScore: 600 + Number(item.userId.slice(-1))
      }))
      return ok({ list: rows, nextCursor: '', hasMore: false })
    }
    if (method === 'POST') {
      const gate = needLevel(state, 2)
      if (gate) return gate
      if (currentSignup(state, demandId)) return fail(2002, '已报名，不能重复提交')
      const signup = {
        signupId: `S${Date.now()}`,
        userId: state.user.userId,
        demandId,
        message: body.message || '',
        auditStatus: 0,
        createdAt: timeOffset(0)
      }
      state.signups[demandId] = [...(state.signups[demandId] || []), signup]
      commit()
      return ok({ signupId: signup.signupId, auditStatus: 0 })
    }
  }

  const auditMatch = url.match(/^\/demands\/([^/]+)\/signups\/([^/]+)$/)
  if (method === 'PATCH' && auditMatch) {
    const [, demandId, signupId] = auditMatch
    const rows = state.signups[demandId] || []
    const target = rows.find((item) => String(item.signupId) === String(signupId))
    if (!target) return fail(1004, '报名记录不存在')
    target.auditStatus = Number(body.action) === 1 ? 1 : 2
    const demand = state.demands.find((item) => String(item.demandId) === String(demandId))
    let formed = false
    if (demand && target.auditStatus === 1) {
      demand.joinedCount = Number(demand.joinedCount || 0) + 1
      if (demand.joinedCount >= demand.needCount) {
        demand.status = 3
        formed = true
      }
    }
    commit()
    return ok({ demandStatus: demand?.status ?? 2, formed })
  }

  const formationMatch = url.match(/^\/demands\/([^/]+)\/formation$/)
  if (method === 'POST' && formationMatch) {
    const demand = state.demands.find((item) => String(item.demandId) === String(formationMatch[1]))
    if (!demand) return fail(1004, '需求不存在')
    demand.status = 3
    commit()
    return ok({ demandStatus: 3 })
  }

  const quitMatch = url.match(/^\/demands\/([^/]+)\/participation$/)
  if (method === 'DELETE' && quitMatch) {
    const demandId = quitMatch[1]
    const rows = state.signups[demandId] || []
    const mine = rows.find((item) => String(item.userId) === String(state.user.userId))
    if (mine) mine.auditStatus = 3
    commit()
    return ok({ left: true })
  }

  const demandDetailMatch = url.match(/^\/demands\/([^/]+)$/)
  if (method === 'GET' && demandDetailMatch) {
    const demand = state.demands.find((item) => String(item.demandId) === String(demandDetailMatch[1]))
    if (!demand) return fail(1004, '需求不存在')
    const signup = currentSignup(state, demand.demandId)
    return ok({ demand, signupStatus: signup ? signup.auditStatus : null })
  }

  if (method === 'POST' && url === '/users/location') {
    return ok({ accepted: true })
  }

  if (method === 'GET' && url === '/nearby/users') {
    const gender = Number(params.gender || 0)
    // 已经是搭子的人不再出现在推荐位（与后端 MatchServiceImpl.nearby 一致），
    // 否则加完好友刷新还在，用户会以为没加上。
    const matchedIds = new Set((Array.isArray(state.matches) ? state.matches : []).map((item) => String(item.userId)))
    const peers = state.peers.filter(
      (peer) =>
        !matchedIds.has(String(peer.userId)) && (gender ? Number(peer.gender) === gender : true)
    )
    const list = peers.map((peer, index) => ({
      ...peer,
      distance: `${((index + 1) * 1.1).toFixed(1)}km`
    }))
    return ok(paginate(list, params))
  }

  if (method === 'POST' && url === '/matches/swipes') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    const targetId = String(body.targetId || '')
    const matched = Number(body.action) === 1 && targetId === '2003'
    if (!matched) {
      return ok({ matched: false, matchId: '', sessionId: '' })
    }

    state.matches = Array.isArray(state.matches) ? state.matches : FALLBACK_MATCHES.slice()
    let session = state.sessions.find((item) => String(item.peerId) === targetId)
    if (!session) {
      const peer = state.peers.find((item) => String(item.userId) === targetId)
      const sessionId = String(3000 + state.sessions.length + 1)
      session = {
        sessionId,
        type: 1,
        memberCount: 2,
        unreadCount: 0,
        title: peer?.nickname || targetId,
        target: { nickname: peer?.nickname || targetId, avatarUrl: peer?.avatarUrl || '' },
        peerId: targetId,
        lastMessage: null,
        updatedAt: timeOffset(0)
      }
      state.sessions.unshift(session)
      state.messages[sessionId] = []
    }
    if (!state.matches.some((item) => String(item.userId) === targetId)) {
      state.matches.unshift({
        matchId: `800${state.matches.length + 1}`,
        userId: targetId,
        nickname: session.target.nickname,
        sessionId: session.sessionId,
        createdAt: timeOffset(0)
      })
    }
    commit()
    return ok({ matched: true, matchId: state.matches[0].matchId, sessionId: session.sessionId })
  }

  if (method === 'GET' && url === '/matches') {
    // 只在"状态里压根没有 matches 字段"（老版本 localStorage）时用兜底数据；
    // 列表被删空就该返回空，否则删完好友一刷新又全回来了。
    const rows = Array.isArray(state.matches) ? state.matches : FALLBACK_MATCHES
    return ok({ ...paginate(rows, params), remainQuota: 8 })
  }

  if (method === 'GET' && url === '/sessions') {
    // 陌生人标记和后端同口径：单聊且两人不是搭子（不在 matches 里）才算陌生人。
    // 这样加完搭子立刻刷新就不带标签，删掉搭子又会变回陌生人。
    const friendIds = new Set((Array.isArray(state.matches) ? state.matches : FALLBACK_MATCHES)
      .map((item) => String(item.userId)))
    const rows = state.sessions.map((item) => {
      if (Number(item.type) !== 1) return { ...item, stranger: false }
      const peer = String(item.peerId || item.target?.userId || '')
      return { ...item, stranger: peer ? !friendIds.has(peer) : false }
    })
    return ok(paginate(rows, params))
  }

  if (method === 'POST' && url === '/sessions') {
    const targetId = String(body.targetId || '')
    if (!targetId || targetId === String(state.user.userId)) return fail(1001, '聊天对象不合法')
    const peer = state.peers.find((item) => String(item.userId) === targetId)
    if (!peer) return fail(1004, '用户不存在')
    let session = state.sessions.find((item) => (
      Number(item.type) === 1
      && (String(item.peerId) === targetId || item.title === peer.nickname)
    ))
    if (session && !session.peerId) session.peerId = targetId
    if (!session) {
      session = {
        sessionId: nextSessionId(state),
        type: 1,
        memberCount: 2,
        unreadCount: 0,
        title: peer.nickname,
        peerId: targetId,
        target: { nickname: peer.nickname, avatarUrl: peer.avatarUrl || '' },
        lastMessage: null,
        updatedAt: timeOffset(0)
      }
      state.sessions.unshift(session)
      state.messages[session.sessionId] = []
      commit()
    }
    return ok({ sessionId: session.sessionId })
  }

  const sessionById = (id) => state.sessions.find((item) => String(item.sessionId) === String(id))

  if (method === 'POST' && url === '/sessions/groups') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    const name = String(body.name || '').trim()
    if (name.length < 2 || name.length > 20) return fail(1001, '群名需为 2-20 个字')
    const ids = Array.isArray(body.memberIds) ? body.memberIds.map((id) => String(id)) : []
    if (!ids.length) return fail(1001, '至少选择一位搭子')
    const sessionId = nextSessionId(state)
    const members = [
      { userId: state.user.userId, nickname: state.user.nickname, role: 1 },
      ...ids.map((id) => {
        const peer = state.peers.find((item) => String(item.userId) === id)
        return { userId: id, nickname: peer?.nickname || `用户 ${id}`, role: 0 }
      })
    ]
    state.sessions.unshift({
      sessionId,
      type: 2,
      memberCount: members.length,
      unreadCount: 0,
      title: name,
      name,
      members,
      lastMessage: null,
      updatedAt: timeOffset(0)
    })
    state.messages[sessionId] = []
    commit()
    return ok({ sessionId, type: 2 })
  }

  const groupAddMatch = url.match(/^\/sessions\/([^/]+)\/members$/)
  if (method === 'POST' && groupAddMatch) {
    const session = sessionById(groupAddMatch[1])
    if (!session) return fail(1004, '会话不存在')
    const ids = Array.isArray(body.userIds) ? body.userIds.map((id) => String(id)) : []
    session.members = Array.isArray(session.members) ? session.members : []
    let added = 0
    ids.forEach((id) => {
      if (session.members.some((item) => String(item.userId) === id)) return
      const peer = state.peers.find((item) => String(item.userId) === id)
      session.members.push({ userId: id, nickname: peer?.nickname || `用户 ${id}`, role: 0 })
      added += 1
    })
    session.memberCount = session.members.length
    commit()
    return ok({ sessionId: session.sessionId, memberCount: session.memberCount, added })
  }

  const groupKickMatch = url.match(/^\/sessions\/([^/]+)\/members\/([^/]+)$/)
  if (method === 'DELETE' && groupKickMatch) {
    const session = sessionById(groupKickMatch[1])
    if (!session) return fail(1004, '会话不存在')
    const me = (session.members || []).find((item) => String(item.userId) === String(state.user.userId))
    if (!me || Number(me.role) !== 1) return fail(1004, '仅群主可以踢人')
    session.members = (session.members || []).filter((item) => String(item.userId) !== String(groupKickMatch[2]))
    session.memberCount = session.members.length
    commit()
    return ok({ sessionId: session.sessionId, memberCount: session.memberCount })
  }

  const groupQuitMatch = url.match(/^\/sessions\/([^/]+)\/quit$/)
  if (method === 'POST' && groupQuitMatch) {
    const session = sessionById(groupQuitMatch[1])
    if (!session) return fail(1004, '会话不存在')
    session.members = (session.members || []).filter(
      (item) => String(item.userId) !== String(state.user.userId)
    )
    state.sessions = state.sessions.filter((item) => String(item.sessionId) !== String(session.sessionId))
    commit()
    return ok({ quited: true })
  }

  const sessionDetailMatch = url.match(/^\/sessions\/([^/]+)$/)
  if (method === 'GET' && sessionDetailMatch) {
    const session = state.sessions.find((item) => String(item.sessionId) === String(sessionDetailMatch[1]))
    if (!session) return fail(1004, '会话不存在')
    const peer = session.peerId
      ? state.peers.find((item) => String(item.userId) === String(session.peerId))
      : null
    return ok({
      session,
      members: Array.isArray(session.members) && session.members.length
        ? session.members
        : [
            { userId: state.user.userId, nickname: state.user.nickname, role: 1 },
            ...(peer
              ? [{ userId: peer.userId, nickname: peer.nickname, role: 0 }]
              : state.peers.slice(0, 2).map((item) => ({ userId: item.userId, nickname: item.nickname, role: 0 })))
          ]
    })
  }

  if (method === 'PUT' && sessionDetailMatch) {
    const session = sessionById(sessionDetailMatch[1])
    if (!session) return fail(1004, '会话不存在')
    const name = String(body.name || '').trim()
    if (name.length < 2 || name.length > 20) return fail(1001, '群名需为 2-20 个字')
    session.name = name
    session.title = name
    commit()
    return ok({ sessionId: session.sessionId, name })
  }

  if (method === 'DELETE' && sessionDetailMatch) {
    state.sessions = state.sessions.filter((item) => String(item.sessionId) !== String(sessionDetailMatch[1]))
    commit()
    return ok({ dissolved: true })
  }

  if (method === 'GET' && url === '/messages') {
    const sessionId = String(params.sessionId || '')
    const rows = state.messages[sessionId] || []
    return ok({ list: rows.slice(), nextCursor: '', hasMore: false })
  }

  if (method === 'POST' && url === '/messages') {
    const sessionId = String(body.sessionId || '')
    const rows = state.messages[sessionId] || []
    state.seq = Number(state.seq || 9102) + 1
    const message = {
      messageId: `M${state.seq}`,
      sessionId,
      seq: state.seq,
      senderId: state.user.userId,
      contentType: Number(body.contentType || 1),
      content: body.content || '',
      cardType: body.cardType ? Number(body.cardType) : undefined,
      bizNo: body.bizNo || undefined,
      clientMsgId: body.clientMsgId,
      status: 1,
      createdAt: timeOffset(0)
    }
    state.messages[sessionId] = [...rows, message]
    const session = state.sessions.find((item) => String(item.sessionId) === sessionId)
    if (session) {
      session.lastMessage = { contentType: message.contentType, content: message.content, createdAt: message.createdAt }
      session.updatedAt = message.createdAt
    }
    commit()
    return ok({ messageId: message.messageId, sequence: message.seq, status: 1 })
  }

  const recallMatch = url.match(/^\/messages\/([^/]+)\/recall$/)
  if (method === 'PATCH' && recallMatch) {
    const messageId = recallMatch[1]
    Object.keys(state.messages).forEach((key) => {
      const target = state.messages[key].find((item) => String(item.messageId) === String(messageId))
      if (target) target.status = 3
    })
    commit()
    return ok({ recalled: true })
  }

  const cardMatch = url.match(/^\/cards\/([^/]+)\/(.+)$/)
  if (method === 'GET' && cardMatch) {
    return ok({ card: buildCard(state, cardMatch[1], cardMatch[2]) })
  }

  if (method === 'POST' && url === '/blacklists') {
    return ok({ blocked: true })
  }

  if (method === 'DELETE' && /^\/blacklists\/[^/]+$/.test(url)) {
    return ok({ blocked: false })
  }

  if (method === 'GET' && url === '/wallet') {
    return ok(state.wallet)
  }

  if (method === 'GET' && url === '/membership') {
    if (refreshMembershipStatus(state)) commit()
    return ok(state.membership)
  }

  if (method === 'GET' && url === '/membership/orders') {
    return ok(paginate(state.membershipOrders || [], params))
  }

  if (method === 'POST' && url === '/membership/orders') {
    const plan = MEMBER_PLANS.find((item) => item.planId === body.planId)
    if (!plan) return fail(1001, '套餐不存在')
    const price = Number(plan.price)
    if (price > Number(state.wallet.available)) return fail(3001, '余额不足')
    const now = new Date()
    const currentExpire = parseTime(state.membership.expireAt)
    const base = Number(state.membership.status) === 1 && currentExpire && currentExpire.getTime() > now.getTime()
      ? currentExpire
      : now
    const expire = new Date(base.getTime() + Number(plan.days) * 86400000)
    const saved = Number(state.membership.totalSaved || 0) + Math.max(0, Number(plan.originalPrice) - price)
    const order = {
      orderNo: `MV${Date.now()}`,
      planId: plan.planId,
      planName: plan.name,
      days: plan.days,
      amount: price.toFixed(2),
      originalAmount: Number(plan.originalPrice).toFixed(2),
      payMethod: '钱包余额',
      status: 2,
      createdAt: formatTime(now)
    }
    state.wallet.available = (Number(state.wallet.available) - price).toFixed(2)
    state.membership = {
      status: 1,
      planId: plan.planId,
      planName: plan.name,
      expireAt: formatTime(expire),
      totalSaved: saved.toFixed(2)
    }
    state.membershipOrders.unshift(order)
    commit()
    return ok({ order, membership: state.membership })
  }

  if (method === 'GET' && url === '/secondhand/items') {
    const mine = params.mine === '1' || params.mine === 1 || params.mine === true
    let rows = (state.secondhandItems || []).slice()
    rows = rows.filter((item) => (
      mine
        ? String(item.sellerId) === String(state.user.userId)
        : Number(item.status) === 1 && String(item.sellerId) !== String(state.user.userId)
    ))
    if (params.category) rows = rows.filter((item) => item.category === params.category)
    if (params.cityCode) rows = rows.filter((item) => String(item.cityCode) === String(params.cityCode))
    if (params.keyword) {
      const keyword = String(params.keyword).toLowerCase()
      rows = rows.filter((item) => `${item.title}${item.description}`.toLowerCase().includes(keyword))
    }
    if (params.sort === 'price_asc') {
      rows.sort((a, b) => Number(a.price) - Number(b.price))
    } else if (params.sort === 'price_desc') {
      rows.sort((a, b) => Number(b.price) - Number(a.price))
    } else {
      rows.sort((a, b) => (parseTime(b.createdAt)?.getTime() || 0) - (parseTime(a.createdAt)?.getTime() || 0))
    }
    return ok(paginate(rows, params))
  }

  if (method === 'POST' && url === '/secondhand/items') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    const title = String(body.title || '').trim()
    const price = Number(body.price || 0)
    if (title.length < 2) return fail(1001, '标题至少 2 个字')
    if (price <= 0) return fail(1001, '价格要大于 0')
    const item = {
      itemId: `S${Date.now()}`,
      title,
      price: price.toFixed(2),
      originalPrice: Number(body.originalPrice || 0).toFixed(2),
      category: body.category || '其他',
      condition: body.condition || '九成新',
      description: body.description || '',
      imageUrl: body.imageUrl || '',
      cityCode: body.cityCode || '',
      sellerId: state.user.userId,
      sellerName: state.user.nickname,
      sellerAuthLevel: state.user.authLevel,
      status: 1,
      viewCount: 0,
      createdAt: formatTime(new Date())
    }
    state.secondhandItems.unshift(item)
    commit()
    return ok({ item })
  }

  const secondhandItemMatch = url.match(/^\/secondhand\/items\/([^/]+)$/)
  if (secondhandItemMatch && method === 'GET') {
    const item = state.secondhandItems.find((row) => String(row.itemId) === secondhandItemMatch[1])
    if (!item) return fail(1004, '商品不存在或已下架')
    item.viewCount = Number(item.viewCount || 0) + 1
    commit()
    return ok({ item, seller: sellerInfo(state, item.sellerId) })
  }

  if (secondhandItemMatch && method === 'PATCH') {
    const item = state.secondhandItems.find((row) => String(row.itemId) === secondhandItemMatch[1])
    if (!item) return fail(1004, '商品不存在')
    if (String(item.sellerId) !== String(state.user.userId)) return fail(1004, '只能管理自己发布的闲置')
    const status = Number(body.status)
    if (![1, 3].includes(status)) return fail(1001, '状态不合法')
    item.status = status
    commit()
    return ok({ item })
  }

  if (method === 'POST' && url === '/secondhand/orders') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    const item = state.secondhandItems.find((row) => String(row.itemId) === String(body.itemId))
    if (!item) return fail(1004, '商品不存在')
    if (Number(item.status) !== 1) return fail(2002, '商品已售出或已下架')
    if (String(item.sellerId) === String(state.user.userId)) return fail(1001, '不能购买自己发布的闲置')
    const pending = state.secondhandOrders.find((order) => (
      String(order.itemId) === String(item.itemId)
      && String(order.buyerId) === String(state.user.userId)
      && [1, 2, 3].includes(Number(order.status))
    ))
    if (pending) return ok({ order: pending, reused: true })
    const order = {
      orderNo: `SH${Date.now()}`,
      itemId: item.itemId,
      itemTitle: item.title,
      itemCategory: item.category,
      amount: item.price,
      buyerId: state.user.userId,
      buyerName: state.user.nickname,
      sellerId: item.sellerId,
      sellerName: item.sellerName,
      status: 1,
      createdAt: formatTime(new Date()),
      paidAt: '',
      shippedAt: '',
      completedAt: ''
    }
    state.secondhandOrders.unshift(order)
    commit()
    return ok({ order, reused: false })
  }

  if (method === 'GET' && url === '/secondhand/orders') {
    const role = String(params.role || 'buyer') === 'seller' ? 'seller' : 'buyer'
    let rows = state.secondhandOrders.filter((order) => (
      role === 'seller'
        ? String(order.sellerId) === String(state.user.userId)
        : String(order.buyerId) === String(state.user.userId)
    ))
    if (params.status) rows = rows.filter((order) => Number(order.status) === Number(params.status))
    rows.sort((a, b) => (parseTime(b.createdAt)?.getTime() || 0) - (parseTime(a.createdAt)?.getTime() || 0))
    return ok(paginate(rows, params))
  }

  const secondhandOrderMatch = url.match(/^\/secondhand\/orders\/([^/]+)\/(payment|shipping|receipt|cancellation)$/)
  if (method === 'POST' && secondhandOrderMatch) {
    const order = state.secondhandOrders.find((row) => String(row.orderNo) === secondhandOrderMatch[1])
    if (!order) return fail(1004, '订单不存在')
    const action = secondhandOrderMatch[2]
    if (action === 'payment') {
      if (String(order.buyerId) !== String(state.user.userId)) return fail(1004, '只能支付自己的订单')
      if (Number(order.status) !== 1) return fail(2002, '订单当前状态不能支付')
      const amount = Number(order.amount)
      if (amount > Number(state.wallet.available)) return fail(3001, '余额不足')
      state.wallet.available = (Number(state.wallet.available) - amount).toFixed(2)
      order.status = 2
      order.paidAt = formatTime(new Date())
      const item = state.secondhandItems.find((row) => String(row.itemId) === String(order.itemId))
      if (item) item.status = 2
      commit()
      return ok({ order })
    }
    if (action === 'shipping') {
      if (String(order.sellerId) !== String(state.user.userId)) return fail(1004, '只能给自己的订单发货')
      if (Number(order.status) !== 2) return fail(2002, '订单当前状态不能发货')
      order.status = 3
      order.shippedAt = formatTime(new Date())
      commit()
      return ok({ order })
    }
    if (action === 'receipt') {
      if (String(order.buyerId) !== String(state.user.userId)) return fail(1004, '只能确认自己的订单')
      if (Number(order.status) !== 3) return fail(2002, '订单还没有发货')
      order.status = 4
      order.completedAt = formatTime(new Date())
      commit()
      return ok({ order })
    }
    if (String(order.buyerId) !== String(state.user.userId) && String(order.sellerId) !== String(state.user.userId)) {
      return fail(1004, '无权操作该订单')
    }
    if (Number(order.status) !== 1) return fail(2002, '只有待付款订单可以取消')
    order.status = 5
    commit()
    return ok({ order })
  }

  if (method === 'POST' && url === '/transfers') {
    const gate = needLevel(state, 2)
    if (gate) return gate
    // 与后端一致：没设密码/密码错/冻结都不允许出账，前端补了 gate 也不能只靠前端
    const payGate = verifyPayPassword(state, body.payPassword)
    if (payGate) return payGate
    const amount = Number(body.amount || 0)
    if (amount <= 0) return fail(1001, '金额不合法')
    if (amount > Number(state.wallet.available)) return fail(3001, '余额不足')
    const risk = amount >= 200 ? 1 : 0
    const transfer = {
      transferNo: `T${Date.now()}`,
      payerId: state.user.userId,
      payeeId: String(body.payeeId),
      amount: amount.toFixed(2),
      scene: Number(body.scene || 1),
      status: risk === 1 ? 1 : 2,
      riskLevel: risk,
      delayUntil: risk === 1 ? timeOffset(5) : '',
      remark: body.remark || '',
      direction: 1,
      createdAt: timeOffset(0)
    }
    state.transfers.unshift(transfer)
    state.wallet.available = (Number(state.wallet.available) - amount).toFixed(2)
    // 对齐后端 TransferMessageNotifier：转账成功必须在会话里留一条转账卡片，
    // 收款方才知道"这笔钱是谁转的"；只有付款方自己在 mock 里看到，未读记给会话即可。
    const session = resolveTransferSession(state, transfer.payeeId, body.sessionId)
    const targetKey = String(session.sessionId)
    state.seq = Number(state.seq || 9102) + 1
    const cardMessage = {
      messageId: `M${state.seq}`,
      sessionId: targetKey,
      seq: state.seq,
      senderId: state.user.userId,
      contentType: 3,
      cardType: 2,
      bizNo: transfer.transferNo,
      clientMsgId: `transfer:${transfer.transferNo}`,
      status: 1,
      createdAt: timeOffset(0)
    }
    const sessionMessages = state.messages[targetKey] || []
    if (!sessionMessages.some((item) => String(item.clientMsgId) === cardMessage.clientMsgId)) {
      state.messages[targetKey] = [...sessionMessages, cardMessage]
    }
    session.lastMessage = { contentType: 3, content: '', createdAt: cardMessage.createdAt }
    session.updatedAt = cardMessage.createdAt
    commit()
    return ok({
      transferNo: transfer.transferNo,
      status: transfer.status,
      delayUntil: transfer.delayUntil,
      riskLevel: risk,
      sessionId: targetKey
    })
  }

  if (method === 'GET' && url === '/transfers') {
    const direction = Number(params.direction || 0)
    const rows = state.transfers.filter((item) => (direction ? Number(item.direction) === direction : true))
    return ok(paginate(rows, params))
  }

  const receiptMatch = url.match(/^\/transfers\/([^/]+)\/receipt$/)
  if (method === 'POST' && receiptMatch) {
    const transfer = state.transfers.find((item) => String(item.transferNo) === String(receiptMatch[1]))
    if (!transfer) return fail(1004, '转账单不存在')
    transfer.status = 2
    transfer.delayUntil = ''
    state.wallet.available = (Number(state.wallet.available) + Number(transfer.amount)).toFixed(2)
    commit()
    return ok({ status: 2 })
  }

  const cancelMatch = url.match(/^\/transfers\/([^/]+)\/cancellation$/)
  if (method === 'POST' && cancelMatch) {
    const transfer = state.transfers.find((item) => String(item.transferNo) === String(cancelMatch[1]))
    if (!transfer) return fail(1004, '转账单不存在')
    if (Number(transfer.status) !== 1) return fail(2002, '当前状态不能撤销')
    transfer.status = 3
    transfer.delayUntil = ''
    state.wallet.available = (Number(state.wallet.available) + Number(transfer.amount)).toFixed(2)
    commit()
    return ok({ status: 3 })
  }

  const transferDetailMatch = url.match(/^\/transfers\/([^/]+)$/)
  if (method === 'GET' && transferDetailMatch) {
    const transfer = state.transfers.find((item) => String(item.transferNo) === String(transferDetailMatch[1]))
    if (!transfer) return fail(1004, '转账单不存在')
    return ok({ transfer })
  }

  // —— 二手（/goods 新接口）转发到本地 /secondhand/* 种子，保证纯 mock 下页面不空 ——
  if (url === '/goods' && method === 'GET') {
    const page = handleMock({ method: 'GET', url: '/secondhand/items', params })
    if (page.code !== 0) return page
    return ok({
      list: page.data.list.map(toGoodsVO),
      nextCursor: page.data.nextCursor,
      hasMore: page.data.hasMore
    })
  }

  if (url === '/goods' && method === 'POST') {
    const created = handleMock({
      method: 'POST',
      url: '/secondhand/items',
      data: {
        title: body.title,
        price: body.price,
        originalPrice: body.originalPrice,
        category: body.category,
        condition: body.condition,
        cityCode: body.cityCode,
        description: body.description,
        imageUrl: Array.isArray(body.images) ? body.images[0] : ''
      }
    })
    if (created.code !== 0) return created
    return ok({ goodsId: created.data.item.itemId })
  }

  const goodsDetailMatch = url.match(/^\/goods\/([^/]+)$/)
  if (goodsDetailMatch && method === 'GET') {
    const detail = handleMock({ method: 'GET', url: `/secondhand/items/${goodsDetailMatch[1]}` })
    if (detail.code !== 0) return detail
    return ok({ goods: toGoodsVO(detail.data.item), seller: detail.data.seller })
  }

  const goodsOrderCreateMatch = url.match(/^\/goods\/([^/]+)\/orders$/)
  if (goodsOrderCreateMatch && method === 'POST') {
    const created = handleMock({
      method: 'POST',
      url: '/secondhand/orders',
      data: { itemId: goodsOrderCreateMatch[1] }
    })
    if (created.code !== 0) return created
    return ok({ orderNo: created.data.order.orderNo })
  }

  if (url === '/goods-orders' && method === 'GET') {
    const page = handleMock({ method: 'GET', url: '/secondhand/orders', params })
    if (page.code !== 0) return page
    return ok({
      list: page.data.list.map(toOrderVO),
      nextCursor: page.data.nextCursor,
      hasMore: page.data.hasMore
    })
  }

  // 支付：页面走 /payments {orderNo, payPassword}，复用二手订单的支付状态机；
  // 会员/增值等其它订单号没有对应二手单，保持原先的"直接成功"行为
  if (url === '/payments' && method === 'POST') {
    const order = (state.secondhandOrders || []).find(
      (row) => String(row.orderNo) === String(body.orderNo)
    )
    if (!order) return ok({ orderNo: body.orderNo, status: 2 })
    const paid = handleMock({ method: 'POST', url: `/secondhand/orders/${body.orderNo}/payment` })
    if (paid.code !== 0) return paid
    return ok({ orderNo: body.orderNo, status: 2 })
  }

  const goodsOrderActionMatch = url.match(/^\/goods-orders\/([^/]+)\/(shipping|receipt|cancellation)$/)
  if (goodsOrderActionMatch && method === 'POST') {
    const result = handleMock({
      method: 'POST',
      url: `/secondhand/orders/${goodsOrderActionMatch[1]}/${goodsOrderActionMatch[2]}`,
      data: body
    })
    if (result.code !== 0) return result
    return ok(result.data)
  }

  const orderMatch = url.match(/^\/orders\/([^/]+)$/)
  if (method === 'GET' && orderMatch) {
    return ok({ status: 2 })
  }

  if (method === 'POST' && url === '/reports') {
    return ok({ reportId: `R${Date.now()}` })
  }

  return ok({})
}
