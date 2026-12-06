import { del, get, post } from './request'

// 接口文档没有单独的好友接口：好友（搭子）= 双向匹配，
// 列表复用 GET /matches，添加复用 POST /matches/swipes（action=1 喜欢）。
export function listFriends({ cursor, size = 20 } = {}) {
  return get('/matches', { cursor, size })
}

export function addFriend(targetId) {
  return post(
    '/matches/swipes',
    { targetId: String(targetId), action: 1 },
    { idempotent: true, idempotencySignature: `add-friend ${targetId}` }
  )
}

/**
 * 删除搭子：后端已提供 DELETE /matches/{targetId}（双向解除关系并归档单聊会话）。
 * 删除后双方都不再是搭子，会话从消息列表消失；对方再发消息会被拒。
 */
export function deleteFriend(targetId) {
  return del(`/matches/${targetId}`)
}
