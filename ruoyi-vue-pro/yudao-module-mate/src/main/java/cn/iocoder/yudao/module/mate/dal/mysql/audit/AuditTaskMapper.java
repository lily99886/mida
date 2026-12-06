package cn.iocoder.yudao.module.mate.dal.mysql.audit;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface AuditTaskMapper extends BaseMapperX<AuditTaskDO> {

    default AuditTaskDO selectByBiz(String bizType, Long bizId) {
        return selectOne(new LambdaQueryWrapperX<AuditTaskDO>()
                .eq(AuditTaskDO::getBizType, bizType)
                .eq(AuditTaskDO::getBizId, bizId));
    }

    /**
     * 批量取审批单。列表页要给每条业务数据补"审批状态 / 驳回原因"，逐条查会 N+1，
     * 这里按 ID 集合一次捞回，服务层再按 bizId 建索引。
     */
    default List<AuditTaskDO> selectByBizIds(String bizType, Collection<Long> bizIds) {
        if (bizIds == null || bizIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapperX<AuditTaskDO>()
                .eq(AuditTaskDO::getBizType, bizType)
                .in(AuditTaskDO::getBizId, bizIds));
    }

    /** 管理端审批队列：可选业务类型 + 状态，按提交时间倒序（待审也按提交先后排） */
    default PageResult<AuditTaskDO> selectPage(PageParam pageParam, String bizType, Integer status) {
        return selectPage(pageParam, new LambdaQueryWrapperX<AuditTaskDO>()
                .eqIfPresent(AuditTaskDO::getBizType, bizType)
                .eqIfPresent(AuditTaskDO::getStatus, status)
                .orderByDesc(AuditTaskDO::getId));
    }

    /** 用户端"我的申请"：游标翻页，只返回本人提交的 */
    default List<AuditTaskDO> selectMineCursor(Long applicantId, String bizType, Long beforeId, int limit) {
        return selectList(new LambdaQueryWrapperX<AuditTaskDO>()
                .eq(AuditTaskDO::getApplicantId, applicantId)
                .eqIfPresent(AuditTaskDO::getBizType, bizType)
                .ltIfPresent(AuditTaskDO::getId, beforeId)
                .orderByDesc(AuditTaskDO::getId)
                .last("LIMIT " + (limit + 1)));
    }

    /**
     * 通过：WHERE status=0 是并发闸门。两个管理员同时点"通过"，第二个影响 0 行，
     * 服务层据此回 2002，而不是把第一次的审批时间/审批人覆盖掉。
     * 同时显式清空 reject_reason，防止"驳回→重提→通过"后还挂着旧原因。
     */
    default int markApproved(Long id, Long auditorId, String auditorName, LocalDateTime now) {
        return update(null, new LambdaUpdateWrapper<AuditTaskDO>()
                .eq(AuditTaskDO::getId, id)
                .eq(AuditTaskDO::getStatus, 0)
                .set(AuditTaskDO::getStatus, 1)
                .set(AuditTaskDO::getAuditTime, now)
                .set(AuditTaskDO::getAuditorId, auditorId)
                .set(AuditTaskDO::getAuditorName, auditorName)
                .set(AuditTaskDO::getRejectReason, null)
                .set(AuditTaskDO::getUpdateTime, now));
    }

    default int markRejected(Long id, String reason, Long auditorId, String auditorName, LocalDateTime now) {
        return update(null, new LambdaUpdateWrapper<AuditTaskDO>()
                .eq(AuditTaskDO::getId, id)
                .eq(AuditTaskDO::getStatus, 0)
                .set(AuditTaskDO::getStatus, 2)
                .set(AuditTaskDO::getAuditTime, now)
                .set(AuditTaskDO::getAuditorId, auditorId)
                .set(AuditTaskDO::getAuditorName, auditorName)
                .set(AuditTaskDO::getRejectReason, reason)
                .set(AuditTaskDO::getUpdateTime, now));
    }

    /** 驳回后重提：status 2 → 0，旧原因/旧审批人/旧审批时间一并清掉 */
    default int markResubmitted(Long id) {
        return update(null, new LambdaUpdateWrapper<AuditTaskDO>()
                .eq(AuditTaskDO::getId, id)
                .eq(AuditTaskDO::getStatus, 2)
                .set(AuditTaskDO::getStatus, 0)
                .set(AuditTaskDO::getRejectReason, null)
                .set(AuditTaskDO::getAuditTime, null)
                .set(AuditTaskDO::getAuditorId, null)
                .set(AuditTaskDO::getAuditorName, null)
                .set(AuditTaskDO::getUpdateTime, LocalDateTime.now())
                .setSql("submit_count = submit_count + 1"));
    }
}
