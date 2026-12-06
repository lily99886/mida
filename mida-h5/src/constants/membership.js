export const MEMBER_PLANS = [
  {
    planId: 'monthly',
    name: '月卡',
    days: 30,
    price: 18,
    originalPrice: 25,
    unit: '约 0.60 元/天',
    tag: ''
  },
  {
    planId: 'quarterly',
    name: '季卡',
    days: 90,
    price: 48,
    originalPrice: 75,
    unit: '约 0.53 元/天',
    tag: '最受欢迎'
  },
  {
    planId: 'annual',
    name: '年卡',
    days: 365,
    price: 168,
    originalPrice: 300,
    unit: '约 0.46 元/天',
    tag: '省 132 元'
  }
]

export const MEMBER_BENEFITS = [
  { icon: 'location-o', title: '优先曝光', desc: '发布的需求优先展示在广场前列' },
  { icon: 'friends-o', title: '搭子推荐 +10', desc: '每天多看 10 位匹配度高的搭子' },
  { icon: 'balance-pay', title: '转账额度提升', desc: '单日转账额度提升到 20,000 元' },
  { icon: 'shield-o', title: '专属会员标识', desc: '个人主页展示会员身份标签' }
]

export const MEMBER_STATUS = {
  0: '未开通',
  1: '生效中',
  2: '已过期'
}

export function findPlan(planId) {
  return MEMBER_PLANS.find((item) => item.planId === planId) || null
}

export function parseDateTime(value) {
  if (!value) return null
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value
  // 后端 LocalDateTime 序列化成毫秒时间戳，new Date('1799243756000') 是 Invalid Date
  if (typeof value === 'number' || /^\d+$/.test(String(value))) {
    const date = new Date(Number(value))
    return Number.isNaN(date.getTime()) ? null : date
  }
  const str = String(value)
  // hybrid 层 toDateTime 产出带 T 的 ISO 串，new Date 原生可解析；
  // 只有空格分隔的 'YYYY-MM-DD HH:mm:ss' 才需把 - 换成 /（Safari 兼容），换在 T 串上会得到 Invalid Date
  const date = new Date(str.includes('T') ? str : str.replace(/-/g, '/'))
  return Number.isNaN(date.getTime()) ? null : date
}

export function daysBetween(from, to) {
  const start = parseDateTime(from)
  const end = parseDateTime(to)
  if (!start || !end) return 0
  return Math.max(0, Math.ceil((end.getTime() - start.getTime()) / 86400000))
}

export function memberDaysLeft(expireAt) {
  if (!expireAt) return 0
  return daysBetween(new Date(), expireAt)
}

export function memberStatusText(membership) {
  if (!membership || Number(membership.status) !== 1) {
    return Number(membership?.status) === 2 ? '已过期' : '未开通'
  }
  const left = memberDaysLeft(membership.expireAt)
  if (left <= 0) return '已过期'
  return `${membership.planName || '会员'} · 剩 ${left} 天`
}
