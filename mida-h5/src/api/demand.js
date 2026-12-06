import { del, get, patch, post, put } from './request'

export function createDemand(payload) {
  return post('/demands', payload, {
    idempotent: true,
    idempotencySignature: `demand ${payload.title} ${payload.startTime}`
  })
}

/** 发起者修改需求（已成团后不可改） */
export function updateDemand(demandId, payload) {
  return put(`/demands/${demandId}`, payload, {
    idempotent: true,
    idempotencySignature: `demand-update ${demandId} ${JSON.stringify(payload)}`
  })
}

/** 发起者删除需求 */
export function deleteDemand(demandId) {
  return del(`/demands/${demandId}`, {}, {
    idempotent: true,
    idempotencySignature: `demand-delete ${demandId}`
  })
}

/** 拼单进度（发起者/参与者都可看） */
export function getDemandProgress(demandId) {
  return get(`/demands/${demandId}/progress`)
}

export function pageDemands({ cityCode, activityType, cursor, size = 10, status = 2 } = {}) {
  return get('/demands', { cityCode, activityType, cursor, size, status })
}

export function getDemand(demandId) {
  return get(`/demands/${demandId}`)
}

export function signupDemand(demandId, { message } = {}) {
  return post(`/demands/${demandId}/signups`, { message }, { idempotent: true })
}

export function auditSignup(demandId, signupId, action) {
  return patch(`/demands/${demandId}/signups/${signupId}`, { action }, {
    idempotent: true,
    idempotencySignature: `signup-audit ${demandId} ${signupId} ${action}`
  })
}

export function listSignups(demandId, { cursor, size = 10 } = {}) {
  return get(`/demands/${demandId}/signups`, { cursor, size })
}

export function formDemand(demandId) {
  return post(`/demands/${demandId}/formation`, {}, { idempotent: true })
}

export function quitDemand(demandId) {
  return del(`/demands/${demandId}/participation`, {}, {
    idempotent: true,
    idempotencySignature: `demand-quit ${demandId}`
  })
}

/** 可参与拼单（先到先得）：招募中、未满员、未截止，排除自己发的和已参与的 */
export function pageJoinableDemands({ cityCode, activityType, cursor, size = 10 } = {}) {
  return get('/demands/joinable', { cityCode, activityType, cursor, size })
}

/** 参与资格预检：返回 canJoin / reason / remain / myStatus，前端据此决定按钮状态 */
export function getJoinEligibility(demandId) {
  return get(`/demands/${demandId}/join-eligibility`)
}

/** 直接参与拼单：后端校验资格与名额，满员自动成团 */
export function joinDemand(demandId) {
  return post(`/demands/${demandId}/join`, {}, {
    idempotent: true,
    idempotencySignature: `demand-join ${demandId}`
  })
}

/** 参与者名单（公开） */
export function listParticipants(demandId) {
  return get(`/demands/${demandId}/participants`)
}

/**
 * 从报名列表里挑出"我"这条的审核状态。
 *
 * 后端详情接口只返回需求本体，报名状态得靠报名列表反查；而报名列表对"发起者/已报名者"才开放，
 * 其他人会拿到 1004。所以这里只做纯函数筛选，调用方把异常吞掉即可。
 * 返回值：0 待审核 / 1 已通过 / 2 已拒绝 / 3 已退出 / null 没报过名。
 */
export function pickMySignupStatus(rows, userId) {
  if (!Array.isArray(rows) || !userId) return null
  const mine = rows.find((row) => String(row?.userId ?? '') === String(userId))
  if (!mine) return null
  const status = Number(mine.auditStatus)
  return Number.isNaN(status) ? null : status
}
