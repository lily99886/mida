package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateMatchDO;

import java.time.LocalDateTime;
import java.util.List;

/**
 * M2 滑动匹配 + 附近的人 Service。
 */
public interface MatchService {

    /** 附近用户卡片 */
    record NearbyUser(Long userId, String nickname, Integer authLevel, Integer schoolId, Double distanceKm,
                      String avatarUrl, Integer gender) {}

    /** 我的搭子（双向匹配）列表项 */
    record MatchItem(Long matchId, Long peerUserId, String peerNickname, String peerAvatarUrl,
                     Integer peerAuthLevel, Integer peerSchoolId, Long sessionId, Integer source,
                     LocalDateTime matchedAt) {}

    /** 上报定位，写入 Redis GEO */
    void reportLocation(Long userId, Double longitude, Double latitude, String cityCode);

    /** 附近的人：GEO 半径查询 + 同校优先/认证加权排序 */
    List<NearbyUser> nearby(Long userId, String cityCode, Double longitude, Double latitude, Double radiusKm);

    /**
     * 附近的人（以"我上次上报的定位"为中心）。
     * 定位来自 Redis GEO，未上报过返回空列表——不猜坐标，避免把外地用户当成附近。
     */
    List<NearbyUser> nearbySelf(Long userId, String cityCode, Double radiusKm, Integer gender);

    /**
     * 两人之间的距离（公里），供名片等单点查询使用。
     *
     * <p>与 {@link #nearbySelf} 同源（Redis GEO），保证"附近的人 251m"和"名片 251m"一致。
     * 任一方未上报定位、或两人不在同一城市 GEO key 下时返回 {@code null}——
     * 算不出来就说"未知"，不能用前端 mock 顶替成一个假距离。</p>
     */
    Double distanceKmBetween(Long me, Long target);

    /** 我的搭子：user_low/user_high 任一为我的匹配，按匹配时间倒序游标 */
    List<MatchItem> listMatches(Long userId, String cursor, int size);

    /** 当日剩余滑动次数（前端展示配额用） */
    int remainSwipeQuota(Long userId);

    /** 滑动：action=1喜欢2跳过。双向喜欢返回匹配关系，否则 null */
    MateMatchDO swipe(Long userId, Long targetId, Integer action);

    /**
     * 互相关注升级为搭子：关注是 M5 的关系，搭子列表却读 mate_match，
     * 两边不打通会出现"互关了但我的搭子里没有、建群时也选不到人"。
     * 这里只补一条匹配记录（幂等），不额外开会话，避免关注动作带来一堆空会话。
     */
    void ensureFollowMatch(Long userId, Long targetId);

    /**
     * 解除搭子（删除好友）。对齐微信语义：关系一旦解除，双方都不再是搭子。
     * 1) 解除双向关注 —— 会话列表的 stranger 判定与好友列表都靠它；
     * 2) 清掉双向喜欢 —— 否则对方残留的"喜欢"会让下一次单向喜欢立刻重新匹配；
     * 3) 物理删除匹配行 —— uk_low_high 是唯一键，逻辑删除会让"重新加好友"永远撞键；
     * 4) 归档单聊会话 —— 双方列表不再显示，再发消息会被拦为"会话不存在"。
     * 关系本就不存在时幂等返回，不报错（重复点删除无感）。
     *
     * @param userId 操作者
     * @param peerId 对方用户 ID
     */
    void removeMatch(Long userId, Long peerId);

    /** 匹配来源：1 滑动 2 成团 3 附近 4 关注 */
    int MATCH_SOURCE_FOLLOW = 4;
}
