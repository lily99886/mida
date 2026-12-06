import { adminHttp } from './http'

export function login({ username, password }) {
  return adminHttp.post('/system/auth/login', { username, password })
}

export function getPermissionInfo() {
  return adminHttp.get('/system/auth/get-permission-info')
}

export function pageAuthRecords(params) {
  return adminHttp.get('/mate/auth-record/page', { params })
}

/** 平台用户（C 端）真实分页：按昵称模糊或用户 ID 精确 */
export function pageUsers(params) {
  return adminHttp.get('/mate/user/page', { params })
}

export function getUserDetail(userId) {
  return adminHttp.get(`/mate/user/${userId}`)
}

/** 处置流水：谁在什么时候封禁/解封，解封后 risk_blacklist 被删也还能看到 */
export function listDispositions(params) {
  return adminHttp.get('/mate/risk/disposition/list', { params })
}
export function reviewAuthRecord(data) {
  return adminHttp.put('/mate/auth-record/review', data)
}

/** 闲置发布审批队列：auditStatus 0待审批 / 1已通过 / 2已驳回 */
export function pageGoodsReview(params) {
  return adminHttp.get('/mate/goods/review/page', { params })
}

/** 审批闲置：action=1 通过（对外可见）/ 2 驳回（必须带 reason） */
export function reviewGoods(data) {
  return adminHttp.put('/mate/goods/review', data)
}

export function pageReports(params) {
  return adminHttp.get('/mate/risk/report/page', { params })
}

export function pageDemands(params) {
  return adminHttp.get('/mate/demand/page', { params })
}

export function reviewDemand(data) {
  return adminHttp.put('/mate/demand/review', data)
}

export function reviewReport(data) {
  return adminHttp.put('/mate/risk/report/review', data)
}

export function addBlacklist(data) {
  return adminHttp.post('/mate/risk/blacklist/add', data)
}

export function removeBlacklist(userId) {
  return adminHttp.delete('/mate/risk/blacklist/remove', { params: { userId } })
}

export function listRiskEvents(userId) {
  return adminHttp.get('/mate/risk/event/list', { params: { userId } })
}

export function scoreRisk(data) {
  return adminHttp.post('/mate/risk/score', data)
}

export function getSensitiveDictVersion() {
  return adminHttp.get('/mate/risk/audit/dict-version')
}

export function checkSensitiveText(text) {
  return adminHttp.post('/mate/risk/audit/check', { text })
}

export function addSensitiveWord(word) {
  return adminHttp.post('/mate/risk/audit/reload', { word })
}

export function pageConfigs(params) {
  return adminHttp.get('/infra/config/page', { params })
}

export function createConfig(data) {
  return adminHttp.post('/infra/config/create', data)
}

export function updateConfig(data) {
  return adminHttp.put('/infra/config/update', data)
}
