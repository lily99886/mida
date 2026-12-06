export const AUTH_LEVEL = {
  1: 'L1 未认证',
  2: 'L2 实名认证',
  3: 'L3 学生认证',
  4: 'L4 校园达人'
}

export const DEMAND_STATUS = {
  0: '草稿',
  1: '审核中',
  2: '招募中',
  3: '已成团',
  4: '进行中',
  5: '已结束',
  6: '已关闭',
  7: '已驳回'
}

export const DEMAND_STATUS_COLOR = {
  1: '#ff7d00',
  2: '#00b42a',
  3: '#165dff',
  4: '#722ed1',
  5: '#86909c',
  6: '#86909c',
  7: '#f53f3f'
}

export const SIGNUP_STATUS = {
  0: '待审核',
  1: '已通过',
  2: '已拒绝',
  3: '已退出',
  4: '已关闭'
}

export const ACTIVITY_TYPES = ['运动', '学习', '餐饮', '出行', '拼单']

export const GENDER_LIMIT = {
  0: '不限性别',
  1: '仅限男生',
  2: '仅限女生'
}

export const FEE_MODE = {
  0: '免费',
  1: 'AA 均摊',
  2: '发起者承担'
}

export const TRANSFER_STATUS = {
  0: '待支付',
  1: '待到账',
  2: '已到账',
  3: '已撤销',
  4: '已冻结'
}

export const TRANSFER_STATUS_COLOR = {
  0: '#ff7d00',
  1: '#165dff',
  2: '#00b42a',
  3: '#86909c',
  4: '#f53f3f'
}

/** 主动转账时可选场景：只允许 1-3，后端 TransferService 对 4/5 会直接拒绝 */
export const TRANSFER_SCENE = {
  1: '直接转账',
  2: '活动分摊',
  3: '二手交易'
}

/**
 * 转账记录的展示文案：4/5 是充值、会员/增值这类"平台侧"资金动作，
 * 由支付中心自动落账，不能用来发起转账，所以单独放一份。
 */
export const TRANSFER_SCENE_TEXT = {
  ...TRANSFER_SCENE,
  4: '钱包充值',
  5: '会员 / 增值服务'
}

export const RISK_LEVEL = {
  0: '低风险',
  1: '中风险，延迟到账',
  2: '高风险，已拦截'
}

export const CARD_TYPE = {
  1: '需求卡',
  2: '转账卡',
  3: '二手卡'
}

export const MESSAGE_STATUS = {
  0: '发送中',
  1: '已送达',
  2: '发送失败',
  3: '已撤回'
}

export const CONTENT_TYPE = {
  1: '文本',
  2: '图片',
  3: '卡片'
}

export const SESSION_TYPE = {
  1: '单聊',
  2: '群聊'
}

export function label(map, value, fallback = '—') {
  if (value === null || value === undefined) return fallback
  return map[value] ?? fallback
}
