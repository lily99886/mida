import { get, patch, post, put } from './request'

// 二手市场直连后端 /goods 与 /goods-orders（后端为唯一定义方）。
// 页面用的是"UI 状态"（1在售/2已售出/3已下架、订单1待付款…5已取消），
// 后端用的是业务状态，这里统一在后端状态上做一次映射，页面不需要知道后端编码。

const ITEM_STATUS = { 0: 1, 1: 2, 2: 2, 3: 3 }
const ORDER_STATUS = { 0: 1, 1: 2, 5: 3, 2: 4, 3: 5, 4: 5 }

// 页面状态 → 后端状态：1待付款0、2待发货1、3待收货5、4已完成2；
// 5已取消在后端是 3已取消 / 4已超时两码，交回前端过滤
const UI_TO_BACKEND_ORDER_STATUS = { 1: 0, 2: 1, 3: 5, 4: 2 }

function pad(value) {
  return String(value).padStart(2, '0')
}

function toDateTime(value) {
  if (!value) return ''
  if (typeof value === 'string' && !/^\d+$/.test(value)) return value
  const date = new Date(Number(value))
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function normalizeItem(goods) {
  if (!goods) return null
  const images = Array.isArray(goods.images) ? goods.images : []
  return {
    itemId: String(goods.goodsId),
    goodsId: String(goods.goodsId),
    sellerId: String(goods.sellerId || ''),
    title: goods.title || '',
    category: goods.category || '',
    price: Number(goods.price || 0),
    originalPrice: goods.originalPrice === null || goods.originalPrice === undefined
      ? null
      : Number(goods.originalPrice),
    condition: goods.condition || '',
    cityCode: goods.cityCode || '',
    description: goods.description || '',
    images,
    imageUrl: images[0] || '',
    status: ITEM_STATUS[Number(goods.status)] ?? 1,
    rawStatus: Number(goods.status),
    // 审批状态：0待审批 1已通过 2已驳回。老数据没有该字段时按已通过处理
    auditStatus: goods.auditStatus === null || goods.auditStatus === undefined ? 1 : Number(goods.auditStatus),
    rejectReason: goods.rejectReason || '',
    auditTime: toDateTime(goods.auditTime),
    viewCount: Number(goods.viewCount || 0),
    createdAt: toDateTime(goods.createTime)
  }
}

function normalizeOrder(order) {
  if (!order) return null
  return {
    orderId: String(order.orderId),
    orderNo: order.orderNo,
    itemId: String(order.goodsId),
    goodsId: String(order.goodsId),
    itemTitle: order.itemTitle || `闲置 #${order.goodsId}`,
    itemCover: order.itemCover || '',
    buyerId: String(order.buyerId || ''),
    buyerName: order.buyerName || '',
    sellerId: String(order.sellerId || ''),
    sellerName: order.sellerName || '',
    amount: Number(order.amount || 0),
    status: ORDER_STATUS[Number(order.status)] ?? 1,
    rawStatus: Number(order.status),
    // 发货信息：1快递 2面交；未发货时后端全为 null
    deliveryType: order.deliveryType === null || order.deliveryType === undefined
      ? null
      : Number(order.deliveryType),
    deliveryTypeText: order.deliveryTypeText || '',
    shipCompany: order.shipCompany || '',
    trackingNo: order.trackingNo || '',
    shippedAt: toDateTime(order.shippedAt),
    receivedAt: toDateTime(order.receivedAt),
    payDeadline: order.payDeadline || '',
    paidAt: toDateTime(order.paidAt),
    createdAt: toDateTime(order.createTime)
  }
}

function toPage(page) {
  return {
    list: (page?.list || []).map(normalizeItem),
    nextCursor: page?.nextCursor || '',
    hasMore: Boolean(page?.hasMore)
  }
}

export function listSecondhandItems({ cursor, size = 10, category, keyword, cityCode, sort, mine } = {}) {
  const params = { cursor: cursor || undefined, size, keyword, cityCode }
  if (category) params.category = category
  // 后端排序值：latest / priceAsc / priceDesc（驼峰）；页面用 low/high，历史别名也一并兼容
  if (sort) {
    params.sort = {
      low: 'priceAsc',
      high: 'priceDesc',
      price_asc: 'priceAsc',
      price_desc: 'priceDesc'
    }[sort] || sort
  }
  if (mine) params.mine = 1
  return get('/goods', params).then(toPage)
}

export function getSecondhandItem(itemId) {
  return get(`/goods/${itemId}`).then((data) => ({
    item: normalizeItem(data?.goods),
    seller: data?.seller
      ? {
          userId: String(data.seller.userId),
          nickname: data.seller.nickname || '',
          authLevel: Number(data.seller.authLevel || 0),
          schoolId: data.seller.schoolId,
          creditScore: Number(data.seller.creditScore || 0)
        }
      : null
  }))
}

export function createSecondhandItem(payload) {
  const images = Array.isArray(payload.images) && payload.images.length
    ? payload.images
    : payload.imageUrl
      ? [payload.imageUrl]
      : []
  return post(
    '/goods',
    {
      title: payload.title,
      category: payload.category,
      price: Number(payload.price),
      originalPrice: payload.originalPrice ? Number(payload.originalPrice) : null,
      condition: payload.condition || null,
      cityCode: payload.cityCode || null,
      description: payload.description || '',
      images
    },
    { idempotent: true, idempotencySignature: `secondhand-item ${payload.title} ${payload.price}` }
  ).then((data) => {
    // 与 getSecondhandItem 保持同一形态（都带 item），页面里 result.item.itemId 和
    // result.itemId 两种读法都能用；后端 status 是 0=在售，页面统一成 1。
    const itemId = String(data?.goodsId ?? '')
    const status = ITEM_STATUS[Number(data?.status)] ?? 1
    const auditStatus = data?.auditStatus === null || data?.auditStatus === undefined ? 0 : Number(data.auditStatus)
    return {
      item: { itemId, goodsId: itemId, status, auditStatus },
      itemId,
      goodsId: itemId,
      status,
      auditStatus
    }
  })
}

/**
 * 修改被驳回/待审批的闲置并重新提交审批。
 * 后端 PUT /goods/{id} 会把审批状态拉回"待审批"并清空旧驳回原因；
 * 已通过的闲置不允许走这里（要改先下架重新发布）。
 */
export function updateSecondhandItemContent(itemId, payload) {
  const images = Array.isArray(payload.images) && payload.images.length
    ? payload.images
    : payload.imageUrl
      ? [payload.imageUrl]
      : []
  return put(
    `/goods/${itemId}`,
    {
      title: payload.title,
      category: payload.category,
      price: Number(payload.price),
      originalPrice: payload.originalPrice ? Number(payload.originalPrice) : null,
      condition: payload.condition || null,
      cityCode: payload.cityCode || null,
      description: payload.description || '',
      images
    },
    { idempotent: true, idempotencySignature: `secondhand-update ${itemId} ${payload.title} ${payload.price}` }
  ).then((data) => ({
    itemId: String(data?.goodsId ?? itemId),
    auditStatus: data?.auditStatus === null || data?.auditStatus === undefined ? 0 : Number(data.auditStatus)
  }))
}

/** 只支持"下架"：后端没有重新上架接口，status=1 由页面提示改走重新发布 */
export function updateSecondhandItem(itemId, payload) {
  if (Number(payload.status) !== 3) {
    return Promise.reject(new Error('暂不支持重新上架，请重新发布'))
  }
  return patch(`/goods/${itemId}/off`, {}, {
    idempotent: true,
    idempotencySignature: `secondhand-off ${itemId}`
  }).then((data) => ({ status: ITEM_STATUS[Number(data)] ?? 3 }))
}

export function createSecondhandOrder(payload) {
  return post(`/goods/${payload.itemId}/orders`, {}, {
    idempotent: true,
    idempotencySignature: `secondhand-order ${payload.itemId}`
  })
}

export function listSecondhandOrders({ cursor, size = 10, role = 'buyer', status } = {}) {
  const backendStatus = UI_TO_BACKEND_ORDER_STATUS[Number(status)]
  return get('/goods-orders', {
    cursor: cursor || undefined,
    size,
    // 后端：role=1 买入 / role=2 卖出
    role: role === 'seller' ? 2 : 1,
    // 状态筛选交给后端，否则先分页再前端过滤会把整页筛空
    status: backendStatus === undefined ? undefined : backendStatus
  }).then((page) => {
    const list = (page?.list || []).map(normalizeOrder)
    const filtered = status ? list.filter((o) => Number(o.status) === Number(status)) : list
    return { list: filtered, nextCursor: page?.nextCursor || '', hasMore: Boolean(page?.hasMore) }
  })
}

/** 支付二手订单：必须带支付密码，成功后后端返回已支付待交付 */
export function paySecondhandOrder(orderNo, payPassword) {
  return post(
    '/payments',
    { orderNo, payPassword },
    { idempotent: true, idempotencySignature: `secondhand-pay ${orderNo}` }
  )
}

/**
 * 卖家发货。快递必须给物流公司+运单号，面交不用；
 * 成功后后端写物流字段并给买家发消息，重复提交同一单号按幂等处理。
 */
export function shipSecondhandOrder(orderNo, payload = {}) {
  const body = {
    deliveryType: Number(payload.deliveryType) === 2 ? 2 : 1,
    shipCompany: payload.shipCompany || '',
    trackingNo: payload.trackingNo || ''
  }
  return post(`/goods-orders/${orderNo}/shipping`, body, {
    idempotent: true,
    // 幂等键带上运单号：同一单补第二次不同单号时不会被当成重复点击吞掉
    idempotencySignature: `secondhand-ship ${orderNo} ${body.deliveryType} ${body.trackingNo}`
  })
}

/** 物流/交易进度：返回节点数组（10待发货 20已发货 30运输中 40已签收 50交易完成 60已取消） */
export function getSecondhandOrderTracks(orderNo) {
  return get(`/goods-orders/${orderNo}/tracks`).then((rows) => (Array.isArray(rows) ? rows : []))
}

/** 卖家待发货数量，用于「我卖出的」页签红点 */
export function getSecondhandToShipCount() {
  return get('/goods-orders/to-ship/count').then((data) => Number(data?.count || 0))
}

export function confirmSecondhandOrder(orderNo) {
  return post(`/goods-orders/${orderNo}/receipt`, {}, {
    idempotent: true,
    idempotencySignature: `secondhand-receipt ${orderNo}`
  })
}

export function cancelSecondhandOrder(orderNo, reason) {
  return post(`/goods-orders/${orderNo}/cancellation`, { reason: reason || '买家取消' }, {
    idempotent: true,
    idempotencySignature: `secondhand-cancel ${orderNo}`
  })
}

/** 旧线下流程入口：按 orderId 确认完成（后端换算成单号走同一套收货逻辑） */
export function confirmOfflineOrder(orderId) {
  return patch(`/goods-orders/${orderId}/confirm`, {}, {
    idempotent: true,
    idempotencySignature: `goods-confirm ${orderId}`
  })
}
