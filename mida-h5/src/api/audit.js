import { get } from './request'

// 统一审批：闲置发布 / 实名认证 / 举报共用同一套状态（0待审批 1已通过 2已驳回）。
// 用户端"我的申请"一次取回三类申请，页面不用分别调三个接口再拼。
export function listMyAuditTasks({ cursor, size = 10, bizType } = {}) {
  return get('/audit/tasks', {
    cursor: cursor || undefined,
    size,
    bizType: bizType || undefined
  })
}
