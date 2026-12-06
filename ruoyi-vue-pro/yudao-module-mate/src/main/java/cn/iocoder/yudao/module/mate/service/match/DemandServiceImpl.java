package cn.iocoder.yudao.module.mate.service.match;

import cn.iocoder.yudao.framework.idempotent.core.annotation.Idempotent;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.im.NotifyRecordDO;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateSignupDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.NotifyRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateDemandMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateSignupMapper;
import cn.iocoder.yudao.module.mate.enums.DemandJoinModeEnum;
import cn.iocoder.yudao.module.mate.enums.DemandStatusEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.event.DemandFormedEvent;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import jakarta.annotation.Resource;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.*;

@Service
@Validated
public class DemandServiceImpl implements DemandService {

    @Resource
    private MateDemandMapper demandMapper;
    @Resource
    private MateSignupMapper signupMapper;
    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private NotifyRecordMapper notifyRecordMapper;
    @Resource
    private RedissonClient redissonClient;
    @Resource
    private ApplicationEventPublisher eventPublisher;
    @Resource
    private AuditService auditService;

    /** 广场允许暴露的需求状态：招募中/已成团/进行中/已结束（审核中、已关闭、草稿不对外） */
    private static final Set<Integer> PUBLIC_STATUS = Set.of(
            DemandStatusEnum.RECRUITING.getStatus(), DemandStatusEnum.FORMED.getStatus(),
            DemandStatusEnum.ONGOING.getStatus(), DemandStatusEnum.FINISHED.getStatus());

    @Override
    @Idempotent(timeout = 10)
    @Transactional(rollbackFor = Exception.class)
    public Long createDemand(Long userId, MateDemandDO demand) {
        if (demand.getTitle() == null || demand.getTitle().trim().isEmpty()
                || demand.getTitle().length() > 60) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getActivityType() == null || demand.getActivityType().trim().isEmpty()) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getLocationName() == null || demand.getLocationName().trim().isEmpty()
                || demand.getLocationName().length() > 120) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getCityCode() == null || !demand.getCityCode().matches("\\d{6}")) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getDescription() != null && demand.getDescription().length() > 1000) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getNeedCount() == null || demand.getNeedCount() < 2 || demand.getNeedCount() > 20) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getStartTime() == null || demand.getStartTime().isBefore(LocalDateTime.now().plusMinutes(10))) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getEndTime() != null && !demand.getEndTime().isAfter(demand.getStartTime())) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getGenderLimit() != null && (demand.getGenderLimit() < 0 || demand.getGenderLimit() > 2)) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getAuthLimit() != null && (demand.getAuthLimit() < 1 || demand.getAuthLimit() > 4)) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getFeeMode() != null && (demand.getFeeMode() < 0 || demand.getFeeMode() > 2)) {
            throw exception(PARAM_INVALID);
        }
        demand.setPublisherId(userId);
        demand.setJoinedCount(1);
        // 未指定参与方式时按活动类型兜底：拼单/团购天然是先到先得，其余仍走报名审核
        Integer joinMode = demand.getJoinMode();
        if (joinMode == null) {
            joinMode = "拼单".equals(demand.getActivityType())
                    ? DemandJoinModeEnum.DIRECT.getMode() : DemandJoinModeEnum.AUDIT.getMode();
        }
        if (!DemandJoinModeEnum.isValid(joinMode)) {
            throw exception(PARAM_INVALID);
        }
        demand.setJoinMode(joinMode);
        // 发布先进入审核中，A1 后台审核通过后才在广场可见
        demand.setStatus(DemandStatusEnum.AUDITING.getStatus());
        demandMapper.insert(demand);
        // 同步落一条审批台账：管理台审核队列、"我的申请"都读同一份数据
        auditService.submit(AuditBizTypeEnum.DEMAND.getType(), demand.getDemandId(), userId,
                "需求：" + demand.getTitle(), summaryOf(demand));
        return demand.getDemandId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reviewDemand(Long demandId, Integer action) {
        reviewDemand(demandId, action, null, null, "系统审核");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reviewDemand(Long demandId, Integer action, String reason, Long auditorId, String auditorName) {
        if (action == null || (action != 1 && action != 2)) {
            throw exception(PARAM_INVALID);
        }
        String trimmed = StrUtil.trim(reason);
        // 驳回必须给出原因：发起者要据此修改重提，没原因等于让人瞎猜
        if (action == 2 && StrUtil.isBlank(trimmed)) {
            throw exception(AUDIT_REASON_REQUIRED);
        }
        if (trimmed != null && trimmed.length() > 255) {
            throw exception(PARAM_INVALID);
        }
        RLock lock = redissonClient.getLock("lock:demand:review:" + demandId);
        lock.lock();
        try {
            MateDemandDO demand = getDemand(demandId);
            if (demand.getStatus() == null || demand.getStatus() != DemandStatusEnum.AUDITING.getStatus()) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            DemandStatusEnum target = action == 1 ? DemandStatusEnum.RECRUITING : DemandStatusEnum.REJECTED;
            if (!DemandStatusEnum.canTransition(demand.getStatus(), target.getStatus())) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            MateDemandDO update = new MateDemandDO();
            update.setDemandId(demandId);
            update.setStatus(target.getStatus());
            // 通过时清空历史驳回原因；驳回时落原因给发起者看
            update.setRejectReason(action == 1 ? "" : trimmed);
            demandMapper.updateById(update);
            // 审批台账与业务状态同事务落库：我的申请/管理台看到的口径与需求状态永远一致
            ensureAuditTask(demand);
            if (action == 1) {
                auditService.approveByBiz(AuditBizTypeEnum.DEMAND.getType(), demandId, auditorId, auditorName);
                notify(demand.getPublisherId(), "DEMAND_APPROVED",
                        "你的需求「" + demand.getTitle() + "」已通过审核，已在广场展示，可以开始招募搭子了");
            } else {
                auditService.rejectByBiz(AuditBizTypeEnum.DEMAND.getType(), demandId, trimmed, auditorId, auditorName);
                notify(demand.getPublisherId(), "DEMAND_REJECTED",
                        "你的需求「" + demand.getTitle() + "」被驳回：" + trimmed + "，修改后可重新提交审核");
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 老数据（本次改造前发布、没有审批台账的需求）在审核时要先把台账补出来，
     * 否则 approveByBiz 会报"审批单不存在"，管理员对着存量需求永远点不了通过。
     */
    private boolean ensureAuditTask(MateDemandDO demand) {
        if (auditService.getByBiz(AuditBizTypeEnum.DEMAND.getType(), demand.getDemandId()) != null) {
            return false;
        }
        auditService.submit(AuditBizTypeEnum.DEMAND.getType(), demand.getDemandId(), demand.getPublisherId(),
                "需求：" + demand.getTitle(), summaryOf(demand));
        return true;
    }

    private String summaryOf(MateDemandDO demand) {
        return StrUtil.maxLength(StrUtil.nullToEmpty(demand.getActivityType()) + " · "
                + StrUtil.nullToEmpty(demand.getLocationName()) + " · "
                + (demand.getNeedCount() == null ? "" : demand.getNeedCount() + "人")
                + (StrUtil.isBlank(demand.getDescription()) ? "" : " · " + demand.getDescription()), 500);
    }

    @Override
    public MateDemandDO getDemand(Long demandId) {
        MateDemandDO demand = demandMapper.selectById(demandId);
        if (demand == null) {
            throw exception(DEMAND_NOT_EXISTS);
        }
        return demand;
    }

    @Override
    public MateDemandDO getDemandForViewer(Long demandId, Long viewerId) {
        MateDemandDO demand = getDemand(demandId);
        if (viewerId != null && viewerId.equals(demand.getPublisherId())) {
            return demand;
        }
        if (!DemandStatusEnum.isPublic(demand.getStatus())) {
            // 审核中、已驳回、已关闭、草稿对非发起者统一按“不存在”处理，避免泄露待审内容
            throw exception(DEMAND_NOT_EXISTS);
        }
        return demand;
    }

    @Override
    public Integer mySignupStatus(Long demandId, Long userId) {
        if (demandId == null || userId == null) {
            return null;
        }
        MateSignupDO signup = signupMapper.selectByDemandAndUser(demandId, userId);
        return signup == null ? null : signup.getAuditStatus();
    }

    @Override
    public CursorPage<MateDemandDO> cursorPage(String cursor, int size, String cityCode, String activityType,
                                               Integer status) {
        return cursorPage(cursor, size, cityCode, activityType, status, "latest");
    }

    @Override
    public CursorPage<MateDemandDO> cursorPage(String cursor, int size, String cityCode, String activityType,
                                               Integer status, String sort) {
        String safeSort = ("hot".equals(sort) || "soon".equals(sort)) ? sort : "latest";
        // 只放行公开状态：传审核中/已关闭/草稿一律降级为"仅招募中"，防止调用方绕过审核
        Integer safeStatus = (status == null || !PUBLIC_STATUS.contains(status))
                ? DemandStatusEnum.RECRUITING.getStatus() : status;
        Long beforeId = null;
        Integer hotValue = null;
        LocalDateTime soonValue = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                if ("latest".equals(safeSort)) {
                    beforeId = Long.valueOf(cursor);
                } else {
                    // 复合游标 "排序值_主键"，与排序字段绑定，翻页不重不漏
                    String[] parts = cursor.split("_");
                    if (parts.length != 2) {
                        throw exception(PARAM_INVALID);
                    }
                    beforeId = Long.valueOf(parts[1]);
                    if ("hot".equals(safeSort)) {
                        hotValue = Integer.valueOf(parts[0]);
                    } else {
                        soonValue = LocalDateTime.ofEpochSecond(Long.parseLong(parts[0]), 0,
                                ZoneOffset.ofHours(8));
                    }
                }
            } catch (NumberFormatException | DateTimeException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        List<MateDemandDO> rows = demandMapper.selectCursorList(safeSort, hotValue, soonValue,
                beforeId, size, cityCode, activityType, safeStatus);
        boolean hasMore = rows.size() > size;
        if (hasMore) {
            rows = rows.subList(0, size);
        }
        String nextCursor = null;
        if (hasMore) {
            MateDemandDO last = rows.get(rows.size() - 1);
            nextCursor = switch (safeSort) {
                case "hot" -> last.getJoinedCount() + "_" + last.getDemandId();
                case "soon" -> last.getStartTime().toEpochSecond(ZoneOffset.ofHours(8)) + "_" + last.getDemandId();
                default -> String.valueOf(last.getDemandId());
            };
        }
        return new CursorPage<>(rows, nextCursor, hasMore);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDemand(Long userId, Long demandId, MateDemandDO patch) {
        MateDemandDO demand = getDemand(demandId);
        if (!demand.getPublisherId().equals(userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        // 已成团/进行中之后不允许改：报名者是基于旧条件报的，改了等于偷换条件
        Integer before = demand.getStatus();
        boolean editable = before != null && (before == DemandStatusEnum.AUDITING.getStatus()
                || before == DemandStatusEnum.RECRUITING.getStatus()
                || before == DemandStatusEnum.REJECTED.getStatus());
        if (!editable) {
            throw exception(DEMAND_STATUS_INVALID);
        }
        if (patch == null) {
            throw exception(PARAM_INVALID);
        }
        if (patch.getTitle() != null && (patch.getTitle().trim().isEmpty() || patch.getTitle().length() > 60)) {
            throw exception(PARAM_INVALID);
        }
        if (patch.getDescription() != null && patch.getDescription().length() > 1000) {
            throw exception(PARAM_INVALID);
        }
        if (patch.getNeedCount() != null
                && (patch.getNeedCount() < 2 || patch.getNeedCount() < demand.getJoinedCount())) {
            throw exception(DEMAND_FULL); // 不能把人数改到比已报名还少
        }
        if (patch.getStartTime() != null && patch.getStartTime().isBefore(LocalDateTime.now().plusMinutes(10))) {
            throw exception(PARAM_INVALID);
        }
        if (patch.getLocationName() != null
                && (patch.getLocationName().trim().isEmpty() || patch.getLocationName().length() > 120)) {
            throw exception(PARAM_INVALID);
        }
        if (patch.getJoinMode() != null && !DemandJoinModeEnum.isValid(patch.getJoinMode())) {
            throw exception(PARAM_INVALID);
        }
        // 不允许通过编辑改归属/状态/人数统计
        patch.setDemandId(demandId);
        patch.setPublisherId(null);
        patch.setStatus(null);
        patch.setJoinedCount(null);
        patch.setRemindFlag(null);
        patch.setRejectReason(null);
        // 已经有人占位后不能改参与方式：否则"已参与"的人会凭空变成"待审核"
        if (patch.getJoinMode() != null && nvl(demand.getJoinedCount()) > 1) {
            patch.setJoinMode(null);
        }
        demandMapper.updateById(patch);
        // 驳回后修改：内容一改就自动重新进入待审核，旧驳回原因清空，避免"改了但仍显示被驳回"
        if (before == DemandStatusEnum.REJECTED.getStatus()) {
            MateDemandDO resubmit = new MateDemandDO();
            resubmit.setDemandId(demandId);
            resubmit.setStatus(DemandStatusEnum.AUDITING.getStatus());
            resubmit.setRejectReason("");
            demandMapper.updateById(resubmit);
            // 台账是这次才补出来的（存量数据）就已是待审批，不用再走重提
            if (!ensureAuditTask(demand)) {
                auditService.resubmitByBiz(AuditBizTypeEnum.DEMAND.getType(), demandId);
            }
        }
        // 审核中改内容：审批台的摘要要跟着变，否则管理员看到的是旧标题
        if (before == DemandStatusEnum.AUDITING.getStatus()
                || before == DemandStatusEnum.REJECTED.getStatus()) {
            MateDemandDO fresh = demandMapper.selectById(demandId);
            if (fresh != null) {
                auditService.updateSummary(AuditBizTypeEnum.DEMAND.getType(), demandId,
                        "需求：" + fresh.getTitle(), summaryOf(fresh));
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submitForAudit(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (!demand.getPublisherId().equals(userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        // 只放行白名单里的跃迁（当前只有 草稿 -> 审核中），避免绕过状态机直接改状态
        if (demand.getStatus() == null
                || !DemandStatusEnum.canTransition(demand.getStatus(), DemandStatusEnum.AUDITING.getStatus())) {
            throw exception(DEMAND_STATUS_INVALID);
        }
        MateDemandDO up = new MateDemandDO();
        up.setDemandId(demandId);
        up.setStatus(DemandStatusEnum.AUDITING.getStatus());
        up.setRejectReason("");
        demandMapper.updateById(up);
        if (!ensureAuditTask(demand)) {
            auditService.resubmitByBiz(AuditBizTypeEnum.DEMAND.getType(), demandId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDemand(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (!demand.getPublisherId().equals(userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        // 已成团/进行中的单子删掉会让别人凭空丢单，必须先结束
        if (demand.getStatus() == DemandStatusEnum.FORMED.getStatus()
                || demand.getStatus() == DemandStatusEnum.ONGOING.getStatus()) {
            throw exception(DEMAND_STATUS_INVALID);
        }
        MateDemandDO up = new MateDemandDO();
        up.setDemandId(demandId);
        up.setStatus(DemandStatusEnum.CLOSED.getStatus());
        demandMapper.updateById(up);
        // 报名记录一并关闭，列表里不会再挂着一堆"待审"
        for (MateSignupDO signup : signupMapper.selectListByDemand(demandId)) {
            MateSignupDO s = new MateSignupDO();
            s.setSignupId(signup.getSignupId());
            s.setAuditStatus(4);
            signupMapper.updateById(s);
        }
        demandMapper.deleteById(demandId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void takedownDemand(Long demandId, String reason) {
        MateDemandDO demand = demandMapper.selectById(demandId);
        if (demand == null) {
            return; // 已删除/不存在，幂等
        }
        MateDemandDO up = new MateDemandDO();
        up.setDemandId(demandId);
        up.setStatus(DemandStatusEnum.CLOSED.getStatus());
        demandMapper.updateById(up);
        for (MateSignupDO signup : signupMapper.selectListByDemand(demandId)) {
            MateSignupDO s = new MateSignupDO();
            s.setSignupId(signup.getSignupId());
            s.setAuditStatus(4);
            signupMapper.updateById(s);
        }
        demandMapper.deleteById(demandId);
        // 用户端要看到"为什么没了"，否则只会以为是自己删错了
        notify(demand.getPublisherId(), "DEMAND_TAKEDOWN",
                StrUtil.blankToDefault(reason, "需求经举报查实已被平台下架"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void quitDemand(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (demand.getPublisherId().equals(userId)) {
            throw exception(PARAM_INVALID); // 发起者应使用删除，而不是"退出"
        }
        RLock lock = redissonClient.getLock("lock:signup:" + demandId);
        lock.lock();
        try {
            MateSignupDO signup = signupMapper.selectByDemandAndUser(demandId, userId);
            if (signup == null || signup.getAuditStatus() == 3 || signup.getAuditStatus() == 4) {
                throw exception(SIGNUP_NOT_EXISTS);
            }
            MateDemandDO fresh = demandMapper.selectById(demandId);
            if (fresh.getStatus() != DemandStatusEnum.RECRUITING.getStatus()
                    && fresh.getStatus() != DemandStatusEnum.FORMED.getStatus()) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            boolean wasPassed = signup.getAuditStatus() == 1;
            MateSignupDO s = new MateSignupDO();
            s.setSignupId(signup.getSignupId());
            s.setAuditStatus(3); // 3 退出
            signupMapper.updateById(s);

            MateDemandDO up = new MateDemandDO();
            up.setDemandId(demandId);
            if (wasPassed) {
                long passed = signupMapper.selectPassedCount(demandId);
                up.setJoinedCount((int) passed + 1); // +1 发布者本人
                if (fresh.getStatus() == DemandStatusEnum.FORMED.getStatus()) {
                    // 成团后有人退出：回到招募中补员（3 -> 2 是合法跃迁）
                    up.setStatus(DemandStatusEnum.RECRUITING.getStatus());
                }
            }
            demandMapper.updateById(up);
            // 取消参与要把名额释放的消息回给发起者，否则他看到的还停在原人数
            if (DemandJoinModeEnum.isDirect(fresh.getJoinMode())) {
                int joined = up.getJoinedCount() == null ? nvl(fresh.getJoinedCount()) : up.getJoinedCount();
                notify(fresh.getPublisherId(), "GROUPBUY_CANCEL",
                        "有人取消了参与「" + fresh.getTitle() + "」，当前 " + joined + "/"
                                + nvl(fresh.getNeedCount()) + "，名额已释放");
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int scanExpiredDemands() {
        LocalDateTime now = LocalDateTime.now();
        int handled = 0;
        // ① 快到点还没满员：提前 6 小时提醒发起者"还没人拼满"
        for (MateDemandDO demand : demandMapper.selectRemindCandidates(now.plusHours(6), 200)) {
            int lack = Math.max(demand.getNeedCount() - demand.getJoinedCount(), 1);
            notify(demand.getPublisherId(), "demand.expiring",
                    "《" + demand.getTitle() + "》将于 " + demand.getStartTime()
                            + " 开始，还差 " + lack + " 人成团，可以再催一下或直接成团");
            MateDemandDO up = new MateDemandDO();
            up.setDemandId(demand.getDemandId());
            up.setRemindFlag(1);
            demandMapper.updateById(up);
            handled++;
        }
        // ② 已过开始时间仍在招募中：关闭并通知发起者与已通过的报名者
        for (MateDemandDO demand : demandMapper.selectExpiredRecruiting(now, 200)) {
            MateDemandDO up = new MateDemandDO();
            up.setDemandId(demand.getDemandId());
            up.setStatus(DemandStatusEnum.CLOSED.getStatus());
            demandMapper.updateById(up);
            notify(demand.getPublisherId(), "demand.expired",
                    "《" + demand.getTitle() + "》已过开始时间且未拼满，已自动关闭");
            for (MateSignupDO signup : signupMapper.selectListByDemand(demand.getDemandId())) {
                if (signup.getAuditStatus() == 1) {
                    notify(signup.getUserId(), "demand.expired",
                            "你报名的《" + demand.getTitle() + "》未拼满已关闭");
                }
            }
            handled++;
        }
        return handled;
    }

    /** 站内通知：写 notify_record，前端消息中心/红点读取 */
    private void notify(Long userId, String bizType, String payload) {
        if (userId == null) {
            return;
        }
        notifyRecordMapper.insert(NotifyRecordDO.builder()
                .userId(userId).level(1).bizType(bizType).payload(payload)
                .sentAt(LocalDateTime.now()).readFlag(0).build());
    }

    @Override
    @Idempotent(timeout = 10)
    @Transactional(rollbackFor = Exception.class)
    public Long signup(Long userId, Long demandId, String message) {
        MateDemandDO demand = getDemand(demandId);
        if (demand.getPublisherId().equals(userId)) {
            throw exception(PARAM_INVALID);
        }
        if (demand.getStatus() != DemandStatusEnum.RECRUITING.getStatus()) {
            throw exception(DEMAND_STATUS_INVALID);
        }
        if (demand.getJoinedCount() >= demand.getNeedCount()) {
            throw exception(DEMAND_FULL);
        }
        SysUserDO user = sysUserMapper.selectById(userId);
        if (user == null || user.getAuthLevel() < demand.getAuthLimit()) {
            throw exception(AUTH_LEVEL_INSUFFICIENT);
        }
        if (demand.getGenderLimit() != 0 && !demand.getGenderLimit().equals(user.getGender())) {
            throw exception(PARAM_INVALID);
        }
        MateSignupDO existing = signupMapper.selectByDemandAndUser(demandId, userId);
        if (existing != null) {
            Integer auditStatus = existing.getAuditStatus();
            // 被发起者拒绝(2)或自己退出(3)之后还能再报一次：复用原来那行，回到待审核。
            // 直接抛重复报名会让"退出"变成不可逆操作，页面上却还挂着「报名参加」按钮。
            if (auditStatus != null && (auditStatus == 2 || auditStatus == 3)) {
                signupMapper.updateById(MateSignupDO.builder()
                        .signupId(existing.getSignupId())
                        .message(message)
                        .auditStatus(0)
                        .creditSnapshot(user.getCreditScore())
                        .build());
                return existing.getSignupId();
            }
            throw exception(SIGNUP_DUPLICATE);
        }
        MateSignupDO signup = MateSignupDO.builder()
                .demandId(demandId).userId(userId).message(message)
                .auditStatus(0).creditSnapshot(user.getCreditScore())
                .build();
        signupMapper.insert(signup);
        return signup.getSignupId();
    }

    @Override
    public void reviewSignup(Long userId, Long demandId, Long signupId, Integer action) {
        if (action == null || (action != 1 && action != 2)) {
            throw exception(PARAM_INVALID);
        }
        MateDemandDO demand = getDemand(demandId);
        if (!demand.getPublisherId().equals(userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        RLock lock = redissonClient.getLock("lock:signup:" + demandId);
        lock.lock();
        try {
            MateSignupDO signup = signupMapper.selectById(signupId);
            if (signup == null || !signup.getDemandId().equals(demandId)) {
                throw exception(SIGNUP_NOT_EXISTS);
            }
            if (action == 1) {
                // 锁内重读需求单，校验状态后重算已通过人数，防超卖
                MateDemandDO fresh = demandMapper.selectById(demandId);
                if (fresh.getStatus() != DemandStatusEnum.RECRUITING.getStatus()) {
                    throw exception(DEMAND_STATUS_INVALID);
                }
                MateSignupDO up = new MateSignupDO();
                up.setSignupId(signupId);
                up.setAuditStatus(1);
                signupMapper.updateById(up);
                long passed = signupMapper.selectPassedCount(demandId);
                int joined = (int) passed + 1; // +1 发布者本人（joinedCount 初始含发布者）
                MateDemandDO dup = new MateDemandDO();
                dup.setDemandId(demandId);
                dup.setJoinedCount(joined);
                if (joined >= fresh.getNeedCount()) {
                    if (!DemandStatusEnum.canTransition(fresh.getStatus(), DemandStatusEnum.FORMED.getStatus())) {
                        throw exception(DEMAND_STATUS_INVALID);
                    }
                    dup.setStatus(DemandStatusEnum.FORMED.getStatus());
                }
                demandMapper.updateById(dup);
                if (dup.getStatus() != null && dup.getStatus() == DemandStatusEnum.FORMED.getStatus()) {
                    eventPublisher.publishEvent(new DemandFormedEvent(demandId, fresh.getPublisherId(),
                            fresh.getNeedCount(), fresh.getFeeMode()));
                }
            } else {
                MateSignupDO up = new MateSignupDO();
                up.setSignupId(signupId);
                up.setAuditStatus(2);
                signupMapper.updateById(up);
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void manualFormation(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (!demand.getPublisherId().equals(userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        RLock lock = redissonClient.getLock("lock:signup:" + demandId);
        lock.lock();
        try {
            MateDemandDO fresh = demandMapper.selectById(demandId);
            if (!DemandStatusEnum.canTransition(fresh.getStatus(), DemandStatusEnum.FORMED.getStatus())) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            MateDemandDO dup = new MateDemandDO();
            dup.setDemandId(demandId);
            dup.setStatus(DemandStatusEnum.FORMED.getStatus());
            demandMapper.updateById(dup);
            eventPublisher.publishEvent(new DemandFormedEvent(demandId, fresh.getPublisherId(),
                    fresh.getNeedCount(), fresh.getFeeMode()));
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<MateSignupDO> listSignupsForOwner(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        boolean owner = demand.getPublisherId().equals(userId);
        // 参与者也要能看到进度：不是发起者时，至少得是报过名的人
        boolean participant = signupMapper.selectByDemandAndUser(demandId, userId) != null;
        if (!owner && !participant) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        return signupMapper.selectListByDemand(demandId);
    }

    @Override
    public List<MateSignupDO> listSignups(Long demandId) {
        return signupMapper.selectListByDemand(demandId);
    }

    // ==================== 拼单/团购：直接参与（先到先得） ====================

    @Override
    public CursorPage<MateDemandDO> cursorPageJoinable(String cursor, int size, String cityCode,
                                                       String activityType, Long viewerId) {
        Long beforeId = null;
        if (StrUtil.isNotBlank(cursor)) {
            try {
                beforeId = Long.valueOf(cursor);
            } catch (NumberFormatException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        int limit = Math.min(Math.max(size, 1), 50);
        List<MateDemandDO> rows = demandMapper.selectJoinable(viewerId, beforeId, limit + 1,
                StrUtil.trimToNull(cityCode), StrUtil.trimToNull(activityType));
        boolean hasMore = rows.size() > limit;
        if (hasMore) {
            rows = rows.subList(0, limit);
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getDemandId()) : null;
        return new CursorPage<>(rows, nextCursor, hasMore);
    }

    @Override
    public JoinEligibility checkJoin(Long demandId, Long userId) {
        return evaluateJoin(getDemand(demandId), userId);
    }

    /**
     * 资格判定只写一处：预检接口与真正参与用同一套口径，
     * 否则会出现"按钮亮着但点下去报错"或反之。
     */
    private JoinEligibility evaluateJoin(MateDemandDO demand, Long userId) {
        int need = nvl(demand.getNeedCount());
        int joined = nvl(demand.getJoinedCount());
        int remain = Math.max(need - joined, 0);
        Integer my = userId == null ? null : mySignupStatus(demand.getDemandId(), userId);
        String reason = null;
        if (userId == null) {
            reason = "请先登录";
        } else if (userId.equals(demand.getPublisherId())) {
            reason = "这是你自己发起的拼单";
        } else if (!DemandJoinModeEnum.isDirect(demand.getJoinMode())) {
            reason = "该需求由发起者逐个审核，请使用报名";
        } else if (demand.getStatus() == null
                || demand.getStatus() != DemandStatusEnum.RECRUITING.getStatus()) {
            reason = statusReason(demand.getStatus());
        } else if (demand.getStartTime() != null && !demand.getStartTime().isAfter(LocalDateTime.now())) {
            reason = "拼单已截止";
        } else if (remain <= 0) {
            reason = "名额已满";
        } else if (my != null && my == 1) {
            reason = "你已参与该拼单";
        } else if (my != null && my == 0) {
            reason = "你的报名还在等待发起者审核";
        } else {
            SysUserDO user = sysUserMapper.selectById(userId);
            if (user == null || nvl(user.getAuthLevel()) < nvl(demand.getAuthLimit())) {
                reason = "需要 L" + Math.max(nvl(demand.getAuthLimit()), 1) + " 实名认证才能参与";
            } else if (demand.getGenderLimit() != null && demand.getGenderLimit() != 0
                    && !demand.getGenderLimit().equals(user.getGender())) {
                reason = "该拼单仅限" + (demand.getGenderLimit() == 1 ? "男生" : "女生") + "参与";
            }
        }
        return new JoinEligibility(reason == null, reason, demand.getJoinMode(), demand.getStatus(),
                need, joined, remain, my, demand.getStartTime());
    }

    private String statusReason(Integer status) {
        if (status == null) {
            return "拼单状态异常";
        }
        if (status == DemandStatusEnum.FORMED.getStatus()) {
            return "拼单已成团";
        }
        if (status == DemandStatusEnum.ONGOING.getStatus()) {
            return "拼单进行中";
        }
        if (status == DemandStatusEnum.FINISHED.getStatus() || status == DemandStatusEnum.CLOSED.getStatus()) {
            return "拼单已结束";
        }
        if (status == DemandStatusEnum.REJECTED.getStatus()) {
            return "拼单未通过审核";
        }
        return "拼单还未开始招募";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MateDemandDO joinDemand(Long userId, Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (userId.equals(demand.getPublisherId())) {
            throw exception(DEMAND_JOIN_SELF);
        }
        RLock lock = redissonClient.getLock("lock:signup:" + demandId);
        lock.lock();
        try {
            // 锁内重读：名额、状态、截止时间都必须以最新数据为准
            MateDemandDO fresh = demandMapper.selectById(demandId);
            if (fresh == null) {
                throw exception(DEMAND_NOT_EXISTS);
            }
            if (!DemandJoinModeEnum.isDirect(fresh.getJoinMode())) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            if (fresh.getStatus() == null || fresh.getStatus() != DemandStatusEnum.RECRUITING.getStatus()) {
                throw exception(DEMAND_STATUS_INVALID);
            }
            if (fresh.getStartTime() != null && !fresh.getStartTime().isAfter(LocalDateTime.now())) {
                throw exception(DEMAND_JOIN_EXPIRED);
            }
            if (nvl(fresh.getJoinedCount()) >= nvl(fresh.getNeedCount())) {
                throw exception(DEMAND_FULL);
            }
            SysUserDO user = sysUserMapper.selectById(userId);
            if (user == null || nvl(user.getAuthLevel()) < nvl(fresh.getAuthLimit())) {
                throw exception(AUTH_LEVEL_INSUFFICIENT);
            }
            if (fresh.getGenderLimit() != null && fresh.getGenderLimit() != 0
                    && !fresh.getGenderLimit().equals(user.getGender())) {
                throw exception(PARAM_INVALID);
            }
            MateSignupDO existing = signupMapper.selectByDemandAndUser(demandId, userId);
            if (existing != null && existing.getAuditStatus() != null
                    && (existing.getAuditStatus() == 0 || existing.getAuditStatus() == 1)) {
                throw exception(SIGNUP_DUPLICATE);
            }
            // 抢名额：SQL 自带 joined_count < need_count，并发下只有一个能成功
            if (demandMapper.increaseJoinedIfRoom(demandId) == 0) {
                throw exception(DEMAND_FULL);
            }
            if (existing == null) {
                signupMapper.insert(MateSignupDO.builder()
                        .demandId(demandId).userId(userId).auditStatus(1)
                        .creditSnapshot(user.getCreditScore()).build());
            } else {
                // 之前被拒/自己退出过：复用原来那行，直接回到"已参与"
                signupMapper.updateById(MateSignupDO.builder()
                        .signupId(existing.getSignupId()).auditStatus(1)
                        .creditSnapshot(user.getCreditScore()).build());
            }
            // 满员即成团（CAS，条件不满足说明还没满，正常继续招募）
            boolean formed = demandMapper.markFormedIfFull(demandId) > 0;
            MateDemandDO after = demandMapper.selectById(demandId);
            notifyJoinResult(fresh, after, user, formed);
            if (formed) {
                eventPublisher.publishEvent(new DemandFormedEvent(demandId, fresh.getPublisherId(),
                        fresh.getNeedCount(), fresh.getFeeMode()));
            }
            return after;
        } finally {
            lock.unlock();
        }
    }

    /** 参与结果回流成站内提醒：发起者知道谁来了，成团时所有参与者都知道可以约交付了 */
    private void notifyJoinResult(MateDemandDO before, MateDemandDO after, SysUserDO user, boolean formed) {
        int need = nvl(after.getNeedCount());
        int joined = nvl(after.getJoinedCount());
        String title = StrUtil.blankToDefault(before.getTitle(), "拼单");
        if (formed) {
            notify(before.getPublisherId(), "GROUPBUY_FORMED",
                    "你的拼单「" + title + "」已满 " + need + " 人成团，可以进群约定交付了");
            for (MateSignupDO signup : signupMapper.selectListByDemand(before.getDemandId())) {
                if (signup.getAuditStatus() != null && signup.getAuditStatus() == 1) {
                    notify(signup.getUserId(), "GROUPBUY_FORMED",
                            "你参与的拼单「" + title + "」已成团，可以去群聊约定交付了");
                }
            }
            return;
        }
        String who = StrUtil.blankToDefault(user.getNickname(), "有用户");
        notify(before.getPublisherId(), "GROUPBUY_JOINED",
                who + " 参与了你的拼单「" + title + "」，当前 " + joined + "/" + need
                        + "，还差 " + Math.max(need - joined, 0) + " 人");
    }

    @Override
    public List<Participant> listParticipants(Long demandId) {
        MateDemandDO demand = getDemand(demandId);
        if (!DemandJoinModeEnum.isDirect(demand.getJoinMode())) {
            // 审核制需求的报名名单只给发起者看，避免把"待审核/被拒"的人暴露出去
            return List.of();
        }
        List<MateSignupDO> signups = signupMapper.selectListByDemand(demandId);
        List<MateSignupDO> passed = new ArrayList<>();
        for (MateSignupDO signup : signups) {
            if (signup.getAuditStatus() != null && signup.getAuditStatus() == 1) {
                passed.add(signup);
            }
        }
        List<Long> userIds = passed.stream().map(MateSignupDO::getUserId).toList();
        Map<Long, SysUserDO> users = new HashMap<>();
        // 一个人都没参与时不能调 selectBatchIds：空集合会拼出 IN () 直接 SQL 语法错误
        if (!userIds.isEmpty()) {
            for (SysUserDO u : sysUserMapper.selectBatchIds(userIds)) {
                users.put(u.getUserId(), u);
            }
        }
        List<Participant> result = new ArrayList<>(passed.size() + 1);
        // 发起者也是拼单里的一个人：进度条把 ta 算进 1/N 了，名单里就得出现，否则对不上
        SysUserDO owner = sysUserMapper.selectById(demand.getPublisherId());
        if (owner != null) {
            result.add(new Participant(owner.getUserId(), owner.getNickname(), owner.getAvatarUrl(),
                    demand.getCreateTime()));
        }
        for (MateSignupDO signup : passed) {
            SysUserDO u = users.get(signup.getUserId());
            result.add(new Participant(signup.getUserId(),
                    u == null ? null : u.getNickname(),
                    u == null ? null : u.getAvatarUrl(),
                    signup.getCreateTime()));
        }
        return result;
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }
}
