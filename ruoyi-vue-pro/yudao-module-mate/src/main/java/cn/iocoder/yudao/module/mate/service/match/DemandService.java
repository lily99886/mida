package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateSignupDO;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

import java.time.LocalDateTime;
import java.util.List;

/**
 * M2 搭子需求单 Service。
 */
public interface DemandService {

    Long createDemand(Long userId, MateDemandDO demand);

    MateDemandDO getDemand(Long demandId);

    /**
     * 需求广场（游标分页）。status 只允许公开状态，传审核中/已关闭/草稿会被降级为"仅招募中"，
     * 防止调用方通过 status 参数绕过审核看到待审内容。
     */
    CursorPage<MateDemandDO> cursorPage(String cursor, int size, String cityCode, String activityType, Integer status);

    /**
     * 广场排序版：sort=latest(默认) / hot(报名人数多优先) / soon(最近开始优先)。
     * 游标与排序字段绑定，翻页不会重复或漏项。
     */
    CursorPage<MateDemandDO> cursorPage(String cursor, int size, String cityCode, String activityType,
                                        Integer status, String sort);

    /** 发起者编辑需求：仅审核中/招募中可改，已成团后不允许改（避免改了别人已报名看到的条件） */
    void updateDemand(Long userId, Long demandId, MateDemandDO patch);

    /** 发起者把草稿提交审核：仅草稿态可提交，其他状态按非法跃迁拦（2002002） */
    void submitForAudit(Long userId, Long demandId);

    /** 发起者删除需求：软删 + 关闭，报名记录一并标记关闭 */
    void deleteDemand(Long userId, Long demandId);

    /**
     * 平台强制下架（举报查实）：不校验归属，软删 + 关闭 + 报名关闭，
     * 并给发起人写一条站内提醒说明原因。已删除的需求重复调用幂等返回。
     */
    void takedownDemand(Long demandId, String reason);

    /** 报名者退出：招募中/已成团可退，成团后退出一律回到招募中补员 */
    void quitDemand(Long userId, Long demandId);

    /** 定时任务：对"快到点还没成团"发提醒、对"已过开始时间仍招募中"关闭，返回处理条数 */
    int scanExpiredDemands();

    /**
     * 用户端查看详情：审核中、已关闭、草稿只允许发起者本人查看；
     * 其他人只能查看已进入广场/已成团/进行中/已结束的需求。
     */
    MateDemandDO getDemandForViewer(Long demandId, Long viewerId);

    /** 后台审核需求：action=1 通过(招募中) / 2 驳回(已驳回 + 原因，发起者可修改重提) */
    void reviewDemand(Long demandId, Integer action);

    /**
     * 后台审核需求（带驳回原因与审核人）：通过 → 招募中并通知发起者；
     * 驳回 → 已驳回 + 原因，审批台账同步更新，"我的申请"能看到原因。
     */
    void reviewDemand(Long demandId, Integer action, String reason, Long auditorId, String auditorName);

    /** 我在这个需求里的报名状态：0待审核 1已通过 2已拒绝 3已退出，null 表示没报过名 */
    Integer mySignupStatus(Long demandId, Long userId);

    Long signup(Long userId, Long demandId, String message);

    /** 发起者审核报名，锁内重算人数触发成团。action=1通过2拒绝 */
    void reviewSignup(Long userId, Long demandId, Long signupId, Integer action);

    /** 发起者手动成团（未满员） */
    void manualFormation(Long userId, Long demandId);

    /** 发起者查看报名列表，非发起者不可查看 */
    List<MateSignupDO> listSignupsForOwner(Long userId, Long demandId);

    /** 内部服务使用，不做用户归属校验 */
    List<MateSignupDO> listSignups(Long demandId);

    // ==================== 拼单/团购：直接参与（先到先得） ====================

    /**
     * 可参与拼单：招募中、直接参与模式、名额未满、未到截止时间，
     * 且排除自己发起的、以及我已经参与/待审核的。
     */
    CursorPage<MateDemandDO> cursorPageJoinable(String cursor, int size, String cityCode,
                                                String activityType, Long viewerId);

    /**
     * 直接参与拼单：校验资格 → 抢名额（CAS）→ 落参与关系 → 满员自动成团。
     * 重复参与、已满员、已结束/截止、自己发起、认证不足都会被明确拦下。
     */
    MateDemandDO joinDemand(Long userId, Long demandId);

    /** 参与资格预检：前端据此决定按钮文案与禁用原因，与 joinDemand 用同一套规则 */
    JoinEligibility checkJoin(Long demandId, Long userId);

    /** 参与者名单（公开信息，用于详情页展示“谁在拼”） */
    List<Participant> listParticipants(Long demandId);

    /** 资格预检结果：canJoin=false 时 reason 可直接展示给用户 */
    record JoinEligibility(boolean canJoin, String reason, Integer joinMode, Integer status,
                           Integer needCount, Integer joinedCount, Integer remain,
                           Integer myStatus, LocalDateTime deadline) {}

    /** 参与者公开信息 */
    record Participant(Long userId, String nickname, String avatarUrl, LocalDateTime joinedAt) {}
}
