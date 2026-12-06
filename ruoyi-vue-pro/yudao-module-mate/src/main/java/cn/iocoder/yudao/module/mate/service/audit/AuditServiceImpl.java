package cn.iocoder.yudao.module.mate.service.audit;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.mysql.audit.AuditTaskMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.enums.audit.AuditStatusEnum;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import jakarta.annotation.Resource;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.AUDIT_BIZ_TYPE_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.AUDIT_REASON_REQUIRED;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.AUDIT_TASK_NOT_EXISTS;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_STATUS_INVALID;

/**
 * 统一审批实现。
 *
 * <p>并发：审批动作带 Redisson 锁 + SQL 里的 {@code WHERE status=0} 双闸门。
 * 锁保证同一审批单串行，SQL 再兜一层——即使锁失效/锁超时，第二个审核请求也只会影响 0 行并拿到 2002。
 *
 * <p>驳回原因：必须非空且不超过 255（列宽），否则 1008002。要求"驳回必填原因"落在服务层而不是前端，
 * 是为了防止其他入口（脚本、后台二次调用）绕过页面把驳回做成无理由。
 */
@Service
@Validated
public class AuditServiceImpl implements AuditService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int TITLE_MAX = 80;
    private static final int DETAIL_MAX = 512;
    private static final int REASON_MAX = 255;

    @Resource
    private AuditTaskMapper auditTaskMapper;
    @Resource
    private RedissonClient redissonClient;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long submit(String bizType, Long bizId, Long applicantId, String title, String detail) {
        assertBiz(bizType, bizId);
        if (applicantId == null || applicantId <= 0) {
            throw exception(PARAM_INVALID);
        }
        AuditTaskDO exist = auditTaskMapper.selectByBiz(bizType, bizId);
        if (exist != null) {
            return exist.getId(); // 幂等：同一份申请不会因为重复提交多出一条待审批
        }
        AuditTaskDO task = AuditTaskDO.builder()
                .bizType(bizType).bizId(bizId).applicantId(applicantId)
                .title(StrUtil.maxLength(StrUtil.nullToEmpty(title), TITLE_MAX))
                .detail(StrUtil.maxLength(StrUtil.nullToEmpty(detail), DETAIL_MAX))
                .status(AuditStatusEnum.PENDING.getStatus())
                .submitCount(1)
                .build();
        try {
            auditTaskMapper.insert(task);
        } catch (DuplicateKeyException ex) {
            // 并发下两个请求同时 insert：后到的读回先到的那条，仍然按幂等处理
            AuditTaskDO winner = auditTaskMapper.selectByBiz(bizType, bizId);
            if (winner == null) {
                throw ex;
            }
            return winner.getId();
        }
        return task.getId();
    }

    @Override
    public void updateSummary(String bizType, Long bizId, String title, String detail) {
        AuditTaskDO task = auditTaskMapper.selectByBiz(bizType, bizId);
        if (task == null || !AuditStatusEnum.PENDING.getStatus().equals(task.getStatus())) {
            return; // 只有待审批的内容才允许改摘要；已通过/已驳回走重提流程
        }
        AuditTaskDO update = new AuditTaskDO();
        update.setId(task.getId());
        update.setTitle(StrUtil.maxLength(StrUtil.nullToEmpty(title), TITLE_MAX));
        update.setDetail(StrUtil.maxLength(StrUtil.nullToEmpty(detail), DETAIL_MAX));
        auditTaskMapper.updateById(update);
    }

    @Override
    public AuditTaskDO getByBiz(String bizType, Long bizId) {
        return auditTaskMapper.selectByBiz(bizType, bizId);
    }

    @Override
    public Map<Long, AuditTaskDO> mapByBiz(String bizType, Collection<Long> bizIds) {
        Map<Long, AuditTaskDO> map = new HashMap<>();
        for (AuditTaskDO task : auditTaskMapper.selectByBizIds(bizType, bizIds)) {
            map.put(task.getBizId(), task);
        }
        return map;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuditTaskDO approveByBiz(String bizType, Long bizId, Long auditorId, String auditorName) {
        return decide(bizType, bizId, true, null, auditorId, auditorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuditTaskDO rejectByBiz(String bizType, Long bizId, String reason, Long auditorId, String auditorName) {
        String trimmed = StrUtil.trim(reason);
        if (StrUtil.isBlank(trimmed)) {
            throw exception(AUDIT_REASON_REQUIRED);
        }
        if (trimmed.length() > REASON_MAX) {
            throw exception(PARAM_INVALID);
        }
        return decide(bizType, bizId, false, trimmed, auditorId, auditorName);
    }

    private AuditTaskDO decide(String bizType, Long bizId, boolean approve, String reason,
                               Long auditorId, String auditorName) {
        assertBiz(bizType, bizId);
        AuditTaskDO task = auditTaskMapper.selectByBiz(bizType, bizId);
        if (task == null) {
            throw exception(AUDIT_TASK_NOT_EXISTS);
        }
        RLock lock = redissonClient.getLock("lock:audit:task:" + task.getId());
        lock.lock();
        try {
            int target = approve ? AuditStatusEnum.APPROVED.getStatus() : AuditStatusEnum.REJECTED.getStatus();
            AuditTaskDO fresh = auditTaskMapper.selectById(task.getId());
            if (fresh == null || !AuditStatusEnum.canTransition(fresh.getStatus(), target)) {
                throw exception(RESOURCE_STATUS_INVALID);
            }
            LocalDateTime now = LocalDateTime.now();
            int rows = approve
                    ? auditTaskMapper.markApproved(task.getId(), auditorId, auditorName, now)
                    : auditTaskMapper.markRejected(task.getId(), reason, auditorId, auditorName, now);
            if (rows == 0) {
                throw exception(RESOURCE_STATUS_INVALID);
            }
            return auditTaskMapper.selectById(task.getId());
        } finally {
            lock.unlock();
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuditTaskDO resubmitByBiz(String bizType, Long bizId) {
        assertBiz(bizType, bizId);
        AuditTaskDO task = auditTaskMapper.selectByBiz(bizType, bizId);
        if (task == null) {
            throw exception(AUDIT_TASK_NOT_EXISTS);
        }
        RLock lock = redissonClient.getLock("lock:audit:task:" + task.getId());
        lock.lock();
        try {
            if (!AuditStatusEnum.canTransition(task.getStatus(), AuditStatusEnum.PENDING.getStatus())) {
                throw exception(RESOURCE_STATUS_INVALID);
            }
            if (auditTaskMapper.markResubmitted(task.getId()) == 0) {
                throw exception(RESOURCE_STATUS_INVALID);
            }
            return auditTaskMapper.selectById(task.getId());
        } finally {
            lock.unlock();
        }
    }

    @Override
    public PageResult<AuditTaskDO> pageAdmin(PageParam pageParam, String bizType, Integer status) {
        if (StrUtil.isNotBlank(bizType) && !AuditBizTypeEnum.isValid(bizType)) {
            throw exception(AUDIT_BIZ_TYPE_INVALID);
        }
        return auditTaskMapper.selectPage(pageParam, StrUtil.emptyToNull(bizType), status);
    }

    @Override
    public CursorPage<AuditTaskDO> pageMine(Long applicantId, String bizType, String cursor, Integer size) {
        if (StrUtil.isNotBlank(bizType) && !AuditBizTypeEnum.isValid(bizType)) {
            throw exception(AUDIT_BIZ_TYPE_INVALID);
        }
        int pageSize = size == null || size <= 0 ? 10 : Math.min(size, MAX_PAGE_SIZE);
        Long beforeId = null;
        if (StrUtil.isNotBlank(cursor)) {
            try {
                beforeId = Long.valueOf(cursor);
            } catch (NumberFormatException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        List<AuditTaskDO> rows = auditTaskMapper.selectMineCursor(applicantId, StrUtil.emptyToNull(bizType),
                beforeId, pageSize);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getId()) : null;
        return new CursorPage<>(rows, nextCursor, hasMore);
    }

    private void assertBiz(String bizType, Long bizId) {
        if (!AuditBizTypeEnum.isValid(bizType) || bizId == null) {
            throw exception(AUDIT_BIZ_TYPE_INVALID);
        }
    }
}
