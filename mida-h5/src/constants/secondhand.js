export const SECONDHAND_CATEGORIES = ['教材', '数码', '生活', '运动', '其他']

export const SECONDHAND_CONDITIONS = ['全新', '九成新', '七成新', '有使用痕迹']

export const SECONDHAND_ITEM_STATUS = {
  1: '在售',
  2: '已售出',
  3: '已下架'
}

export const SECONDHAND_ITEM_STATUS_COLOR = {
  1: '#00b42a',
  2: '#86909c',
  3: '#ff7d00'
}

export const SECONDHAND_ORDER_STATUS = {
  1: '待付款',
  2: '待发货',
  3: '待收货',
  4: '已完成',
  5: '已取消'
}

/** 交付方式：快递要填物流公司+运单号，面交不需要 */
export const SECONDHAND_DELIVERY_TYPES = [
  { value: 1, label: '快递发货', tip: '填写物流公司与运单号，买家可跟踪进度' },
  { value: 2, label: '当面交付', tip: '线下自提/面交，无需运单号' }
]

export const SECONDHAND_SHIP_COMPANIES = ['顺丰速运', '京东物流', '中通快递', '圆通速递', '韵达快递', '极兔速递', '邮政EMS', '其他']

/** 物流进度节点：与后端 goods_order_track.node 一一对应 */
export const SECONDHAND_TRACK_NODES = {
  10: { title: '待发货', icon: 'pending-payment' },
  20: { title: '已发货', icon: 'logistics' },
  30: { title: '运输中', icon: 'send-gift-o' },
  40: { title: '已签收', icon: 'checked' },
  50: { title: '交易完成', icon: 'success' },
  60: { title: '已取消', icon: 'close' }
}

/** 正向进度条顺序（取消是旁路，不占进度位） */
export const SECONDHAND_PROGRESS_NODES = [10, 20, 30, 40, 50]

export const SECONDHAND_ORDER_STATUS_COLOR = {
  1: '#ff7d00',
  2: '#165dff',
  3: '#722ed1',
  4: '#00b42a',
  5: '#86909c'
}

const CATEGORY_THEMES = {
  教材: { color: '#3b5bdb', background: '#edf2ff', icon: 'bookmark-o' },
  数码: { color: '#0b7285', background: '#e3fafc', icon: 'phone-o' },
  生活: { color: '#a15c00', background: '#fff4e6', icon: 'home-o' },
  运动: { color: '#e8590c', background: '#fff0e6', icon: 'fire-o' },
  其他: { color: '#5f3dc4', background: '#f3f0ff', icon: 'apps-o' }
}

export function categoryTheme(category) {
  return CATEGORY_THEMES[category] || CATEGORY_THEMES['其他']
}

export function itemStatusColor(status) {
  return SECONDHAND_ITEM_STATUS_COLOR[Number(status)] || '#86909c'
}

export function orderStatusColor(status) {
  return SECONDHAND_ORDER_STATUS_COLOR[Number(status)] || '#86909c'
}
