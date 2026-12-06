package cn.iocoder.yudao.module.mate.service.risk;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskReportDO;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

/**
 * M6 举报工单 + 黑名单 Service。
 */
public interface ReportService {

    Long createReport(Long reporterId, Integer targetType, Long targetId, Integer reason, String evidenceRef);

    /** 审批工单：action=1 通过并处置（可拉黑/下架/扣分）2 驳回（必须填原因） */
    void reviewReport(Long reportId, Integer action, String reason, String operator, Long auditorId);

    /** 我的举报：含审批状态与驳回原因，供用户端"我的举报"查看 */
    CursorPage<RiskReportDO> myReports(Long reporterId, String cursor, Integer size);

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
