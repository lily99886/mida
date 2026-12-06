package cn.iocoder.yudao.module.mate.service.im;

import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

import java.time.LocalDateTime;
import java.util.List;

/**
 * M3 会话 Service。
 */
public interface ImSessionService {

    /** 会话列表（含未读数），游标按最近活跃倒序 */
    CursorPage<SessionItem> listSessions(Long userId, String cursor, int size);

    /** 会话详情 + 成员，非成员返回 1004 */
    SessionDetail getSessionDetail(Long userId, Long sessionId);

    /** 匹配成功建单聊，幂等：同一 matchId 只建一个会话 */
    Long createSingleSession(Long userLowId, Long userHighId, Long matchId);

    /**
     * 主动发起单聊（群聊里点成员发起转账 / 私聊入口共用）。
     * 幂等按"两人之间已存在的单聊"判定，不依赖 matchId；自己聊自己返回 1001。
     */
    Long getOrCreateSingleSession(Long userId, Long targetUserId);

    /** 成团建群，幂等：同一 demandId 只建一个会话 */
    Long createGroupSession(Long demandId, Long ownerId, List<Long> memberIds);

    /** 手动建群（建群者即群主，role=1），群名 2-20 字，至少含建群者之外 1 人 */
    Long createCustomGroup(Long ownerId, String name, List<Long> memberIds);

    /** 拉人进群：任意群成员都可拉，已在内的人静默跳过；返回实际新增人数 */
    int addMembers(Long operatorId, Long sessionId, List<Long> userIds);

    /** 踢人出群：仅群主可操作，且不能用它踢自己（退群走 quitSession） */
    void removeMember(Long operatorId, Long sessionId, Long targetUserId);

    /** 修改群名：仅群主 */
    void renameGroup(Long operatorId, Long sessionId, String name);

    /** 退群：普通成员直接退出；群主必须先把群解散，避免群主走了没人能管 */
    void quitGroup(Long userId, Long sessionId);

    /** 解散群：仅群主，解散后会话对所有人不可见 */
    void dissolveGroup(Long operatorId, Long sessionId);

    /**
     * 解除搭子后归档双方之间的全部单聊会话：status=2 后双方会话列表都不再显示，
     * 且发消息会被「会话不存在」拦下（等价微信"对方还不是你的好友，需重新添加"）。
     *
     * <p>按"两人之间的单聊"而不是"这个 match 绑定的会话"来归档：
     * 先转账后成为搭子、或从群聊发起过私聊时，同一个人的单聊会话可能有好几个
     * （match_id 为空或指向别的 match），只归档一个会留下"删了好友但聊天还在"的残局。</p>
     */
    void archiveSinglesBetween(Long userId, Long peerId);

    /** 非会话成员抛 1004 */
    void assertMember(Long userId, Long sessionId);

    List<Long> listMemberIds(Long sessionId);

    /** 已读位点只前进不后退 */
    void markRead(Long userId, Long sessionId, Long seq);

    record SessionItem(Long sessionId, Integer type, Long demandId, Long matchId, Integer memberCount,
                       Long maxSequence, Integer status, LocalDateTime lastActiveTime, Long unreadCount,
                       // 以下为会话列表展示用：单聊的对方信息、最后一条消息摘要、是否陌生人
                       Long peerUserId, String peerNickname, String peerAvatarUrl, Integer peerAuthLevel,
                       Long lastSenderId, String lastSenderNickname, String lastContent, Boolean stranger,
                       String name) {
    }

    /**
     * 群成员。只带 userId 时页面只能显示 19 位雪花号，
     * 所以昵称/头像/等级一起给出（群成员面板、@人、转账选人都要用）。
     */
    record MemberItem(Long userId, Integer role, Long lastReadSeq,
                      String nickname, String avatarUrl, Integer authLevel) {
    }

    record SessionDetail(SessionItem session, List<MemberItem> members) {
    }
}
