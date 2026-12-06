export const ERROR_ACTIONS = {
  FIELD: 'field',
  LOGIN: 'login',
  VERIFY: 'verify',
  FORBIDDEN: 'forbidden',
  RETRY: 'retry',
  REFRESH: 'refresh',
  RECHARGE: 'recharge',
  QUOTA: 'quota',
  RISK: 'risk',
  CONTENT: 'content',
  SILENT: 'silent'
}

export const BIZ_ERRORS = {
  1001: { message: '参数校验失败，请检查填写内容', action: ERROR_ACTIONS.FIELD, level: 1 },
  1002: { message: '登录已过期，请重新登录', action: ERROR_ACTIONS.LOGIN, level: 2 },
  1003: { message: '认证等级不足，请先完成认证', action: ERROR_ACTIONS.VERIFY, level: 1 },
  1004: { message: '无权访问该资源', action: ERROR_ACTIONS.FORBIDDEN, level: 1 },
  2001: { message: '同一请求正在处理中，请稍后重试', action: ERROR_ACTIONS.RETRY, level: 0 },
  2002: { message: '当前状态不允许该操作，请刷新后重试', action: ERROR_ACTIONS.REFRESH, level: 1 },
  3001: { message: '余额不足，请先充值', action: ERROR_ACTIONS.RECHARGE, level: 1 },
  3002: { message: '超出限额或频次限制', action: ERROR_ACTIONS.QUOTA, level: 1 },
  3003: { message: '触发风控拦截，请稍后再试', action: ERROR_ACTIONS.RISK, level: 1 },
  4001: { message: '内容命中敏感词，请修改后重试', action: ERROR_ACTIONS.CONTENT, level: 1 },
  5001: { message: '支付回调验签失败', action: ERROR_ACTIONS.SILENT, level: 2 },
  // 5003/5006 由支付密码弹窗自己展示（还能提示剩余次数），这里静默避免双重提示
  5002: { message: '请先设置支付密码', action: ERROR_ACTIONS.SILENT, level: 1 },
  5003: { message: '支付密码错误', action: ERROR_ACTIONS.SILENT, level: 1 },
  5004: { message: '订单已超时关闭，请重新下单', action: ERROR_ACTIONS.REFRESH, level: 1 },
  5005: { message: '订单已支付，请勿重复支付', action: ERROR_ACTIONS.REFRESH, level: 1 },
  5006: { message: '支付密码连续错误 5 次，支付功能已冻结 1 小时', action: ERROR_ACTIONS.SILENT, level: 2 },
  5007: { message: '请先完成实名认证后再使用支付功能', action: ERROR_ACTIONS.VERIFY, level: 1 },
  1001001: { message: '用户不存在', action: ERROR_ACTIONS.FIELD, level: 1 },
  1001005: { message: '该QQ邮箱尚未绑定手机号，请先绑定', action: ERROR_ACTIONS.SILENT, level: 1 },
  1001006: { message: '该QQ邮箱已绑定其他账号', action: ERROR_ACTIONS.SILENT, level: 1 },
  1001007: { message: '验证码邮件发送失败，请稍后重试', action: ERROR_ACTIONS.RETRY, level: 1 },
  1001008: { message: '邮件服务未配置，请联系管理员', action: ERROR_ACTIONS.SILENT, level: 2 },
  1002003: { message: '需求人数已满', action: ERROR_ACTIONS.REFRESH, level: 1 },
  1006003: { message: '图片不合法：仅支持 jpg/png/gif/webp，单张不超过 5MB', action: ERROR_ACTIONS.FIELD, level: 1 }
}

export const DEFAULT_ERROR = {
  message: '服务异常，请稍后再试',
  action: ERROR_ACTIONS.RETRY,
  level: 1
}

export function resolveBizError(code, message) {
  const mapped = BIZ_ERRORS[code] || {
    ...DEFAULT_ERROR,
    message: message || DEFAULT_ERROR.message
  }
  return {
    code,
    action: mapped.action,
    level: mapped.level,
    message: mapped.message
  }
}

export function errorTextOf(code) {
  return (BIZ_ERRORS[code] || DEFAULT_ERROR).message
}
