package cn.iocoder.yudao.module.mate.service.risk;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskReportDO;

/**
 * M6 举报工单 + 黑名单 Service。
 */
public interface ReportService {

    Long createReport(Long reporterId, Integer targetType, Long targetId, Integer reason, String evidenceRef);

    /** 处置工单：action=1处置(可拉黑对象)2驳回 */
    void reviewReport(Long reportId, Integer action, String operator);

    PageResult<RiskReportDO> pageReport(PageParam pageParam, Integer status);

    void addBlacklist(Long userId, Integer type, String reason);

    /**
     * 带操作人的封禁：多写一条 {@code risk_disposition} 流水，
     * 这样管理端"点查看"能看到"谁在什么时候因为什么封了我"。
     */
    void addBlacklist(Long userId, Integer type, String reason, Long operatorId, String operatorName);

    void removeBlacklist(Long userId);

    void removeBlacklist(Long userId, Long operatorId, String operatorName);
}
