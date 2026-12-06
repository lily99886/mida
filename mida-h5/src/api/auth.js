import { del, get, post, put } from './request'

export function sendSmsCode(phone) {
  return post('/auth/sms-codes', { phone }, { idempotent: false })
}

export function sendEmailCode(email) {
  return post('/auth/email-codes', { email }, { idempotent: false })
}

export function loginByEmail(payload) {
  return post('/auth/email-sessions', payload)
}

export function bindEmailAndLogin(payload) {
  return post('/auth/email-bind-sessions', payload, {
    idempotent: true,
    idempotencySignature: `email-bind ${payload.email} ${payload.phone}`
  })
}

export function register(payload) {
  return post('/auth/registrations', payload, {
    idempotent: true,
    idempotencySignature: `register ${payload.phone}`
  })
}

/** 验证码登录（注册也走这里：先注册再登录） */
export function login(payload) {
  return post('/auth/sessions', payload)
}

/** 账号密码登录：手机号 + 登录密码 */
export function loginByPassword(payload) {
  return post('/auth/password-sessions', payload)
}

export function submitVerification(payload) {
  return post('/auth/verifications', payload, {
    idempotent: true,
    idempotencySignature: `verification ${payload.authType} ${payload.materialDigest}`
  })
}

export function getVerification(recordId) {
  return get(`/auth/verifications/${recordId}`)
}

/** 我的认证记录（游标，历史一直保留） */
export function listVerifications({ cursor, size = 10 } = {}) {
  return get('/auth/verifications', { cursor, size })
}

/** 我的实名状态：已认证时给脱敏姓名/证件号，以及是否有变更在审核 */
export function getIdentityStatus() {
  return get('/auth/identity')
}

export function getPasswordState() {
  return get('/auth/password')
}

export function setLoginPassword(payload) {
  return put('/auth/password', payload, {
    idempotent: true,
    idempotencySignature: `password ${payload.oldPassword || ''}`
  })
}

export function getPayPasswordState() {
  return get('/auth/pay-password')
}

export function setPayPassword(payload) {
  return post('/auth/pay-password', payload, {
    idempotent: true,
    idempotencySignature: `pay-password ${payload.newPayPassword}`
  })
}

export function getProfile() {
  return get('/users/profile')
}

export function updateProfile(payload) {
  return put('/users/profile', payload, {
    idempotent: true,
    idempotencySignature: `profile ${JSON.stringify(payload)}`
  })
}

export function getUserCard(userId, options = {}) {
  return get(`/users/${userId}/card`, undefined, options)
}

export function getUserHomepage(userId, options = {}) {
  return get(`/users/${userId}/homepage`, undefined, options)
}

export function reportLocation(payload) {
  return post('/users/location', payload)
}

export function blockUser(userId) {
  return post('/blacklists', { blockedUserId: userId }, {
    idempotent: true,
    idempotencySignature: `blacklist-add ${userId}`
  })
}

export function unblockUser(userId) {
  return del(`/blacklists/${userId}`, {}, {
    idempotent: true,
    idempotencySignature: `blacklist-del ${userId}`
  })
}

export function listBlacklist() {
  return get('/blacklists')
}
