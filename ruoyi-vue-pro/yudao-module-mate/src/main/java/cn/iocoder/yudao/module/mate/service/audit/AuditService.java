package cn.iocoder.yudao.module.mate.service.audit;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

import java.util.Collection;
import java.util.Map;

/**
 * 统一审批。三种业务只负责"提交申请"和"审批通过后的业务落地"，
 * 状态流转、审批时间、驳回原因、重提清零全部由这里统一保管。
 */
public interface AuditService {

    /** 提交审批：同一 (bizType,bizId) 已存在则幂等返回原单号 */
    Long submit(String bizType, Long bizId, Long applicantId, String title, String detail);

    /** 待审批期间修改了内容：同步审批台摘要，不改变状态 */
    void updateSummary(String bizType, Long bizId, String title, String detail);

    AuditTaskDO getByBiz(String bizType, Long bizId);

    /** 批量补状态用：key 是 bizId */
    Map<Long, AuditTaskDO> mapByBiz(String bizType, Collection<Long> bizIds);

    /** 通过：仅待审批可调，写审批时间与审批人 */
    AuditTaskDO approveByBiz(String bizType, Long bizId, Long auditorId, String auditorName);

    /** 驳回：仅待审批可调，原因必填 */
    AuditTaskDO rejectByBiz(String bizType, Long bizId, String reason, Long auditorId, String auditorName);

    /** 驳回后重新提交：回到待审批，清空旧原因与旧审批时间，提交次数 +1 */
    AuditTaskDO resubmitByBiz(String bizType, Long bizId);

    PageResult<AuditTaskDO> pageAdmin(PageParam pageParam, String bizType, Integer status);

    CursorPage<AuditTaskDO> pageMine(Long applicantId, String bizType, String cursor, Integer size);
}
