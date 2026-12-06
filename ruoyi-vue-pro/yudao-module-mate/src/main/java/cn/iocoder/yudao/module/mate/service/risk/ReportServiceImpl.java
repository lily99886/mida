package cn.iocoder.yudao.module.mate.service.risk;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskBlacklistDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskDispositionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskReportDO;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskBlacklistMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskDispositionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskReportMapper;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
import cn.iocoder.yudao.module.mate.service.match.DemandService;
import cn.iocoder.yudao.module.mate.service.moment.MomentPostService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.REPORT_NOT_EXISTS;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.REPORT_TARGET_NOT_EXISTS;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_STATUS_INVALID;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.im.ImSessionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateDemandMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.moment.MomentPostMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletTransferMapper;
import cn.iocoder.yudao.module.mate.service.user.CreditService;

@Service
public class ReportServiceImpl implements ReportService {

    /** 举报对象类型：1用户 2动态 3会话 4转账 5二手 6搭子需求 */
    private static final int TARGET_USER = 1;
    private static final int TARGET_POST = 2;
    private static final int TARGET_SESSION = 3;
    private static final int TARGET_TRANSFER = 4;
    private static final int TARGET_GOODS = 5;
    private static final int TARGET_DEMAND = 6;

    @Resource
    private RiskReportMapper reportMapper;
    @Resource
    private RiskBlacklistMapper blacklistMapper;
    @Resource
    private RiskDispositionMapper dispositionMapper;
    @Resource
    private DemandService demandService;
    @Resource
    private GoodsService goodsService;
    @Resource
    private MomentPostService momentPostService;
    @Resource
    private GoodsItemMapper goodsItemMapper;
    @Resource
    private MateDemandMapper mateDemandMapper;
    @Resource
    private MomentPostMapper momentPostMapper;
    @Resource
    private SysUserMapper sysUserMapper;
    @Resource
    private ImSessionMapper imSessionMapper;
    @Resource
    private WalletTransferMapper walletTransferMapper;
    @Resource
    private CreditService creditService;
    @Resource
    private AuditService auditService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createReport(Long reporterId, Integer targetType, Long targetId, Integer reason, String evidenceRef) {
        assertTargetExists(targetType, targetId);
        RiskReportDO report = RiskReportDO.builder()
                .reporterId(reporterId).targetType(targetType).targetId(targetId)
                .reason(reason).evidenceRef(evidenceRef).status(0)
                .deadlineAt(LocalDateTime.now().plusHours(24))
                .build();
        reportMapper.insert(report);
        // 举报进统一审批队列。审批通过前不做任何处置：不拉黑、不下架、不扣分。
        auditService.submit(AuditBizTypeEnum.REPORT.getType(), report.getReportId(), reporterId,
                "举报：" + targetTypeName(targetType), reasonName(targetType, reason));
        return report.getReportId();
    }

    private static String targetTypeName(Integer targetType) {
        return switch (targetType) {
            case TARGET_USER -> "用户";
            case TARGET_POST -> "动态";
            case TARGET_SESSION -> "会话";
            case TARGET_TRANSFER -> "转账";
            case TARGET_GOODS -> "二手商品";
            case TARGET_DEMAND -> "搭子需求";
            default -> "其他";
        };
    }

    /** 举报理由只存数字，审批台要给人看，这里换成可读文案（与前端选项一致） */
    private static String reasonName(Integer targetType, Integer reason) {
        String[] user = {"骚扰、辱骂或威胁", "虚假身份或冒充他人", "诱导私下交易、诈骗", "其他违规行为"};
        String[] content = {"虚假活动信息", "内容低俗或违规", "诱导线下交易", "其他违规内容"};
        if (reason == null || reason < 1) {
            return "未填写理由";
        }
        String[] table = targetType != null && targetType == TARGET_USER ? user : content;
        return reason <= table.length ? table[reason - 1] : "理由 #" + reason;
    }

    /**
     * 举报目标必须真实存在：否则可以对着不存在的 id 无限刷举报工单（B-13）。
     * 目标已软删同样视为不存在——逻辑删除由 BaseMapperX 的 selectById 过滤。
     */
    private void assertTargetExists(Integer targetType, Long targetId) {
        if (targetType == null || targetId == null) {
            throw exception(PARAM_INVALID);
        }
        boolean exists = switch (targetType) {
            case TARGET_USER -> sysUserMapper.selectById(targetId) != null;
            case TARGET_POST -> momentPostMapper.selectById(targetId) != null;
            case TARGET_SESSION -> imSessionMapper.selectById(targetId) != null;
            case TARGET_TRANSFER -> walletTransferMapper.selectById(targetId) != null;
            case TARGET_GOODS -> goodsItemMapper.selectById(targetId) != null;
            case TARGET_DEMAND -> mateDemandMapper.selectById(targetId) != null;
            // 1-6 之外的目标类型没有定义，属于参数问题而不是"目标不存在"
            default -> throw exception(PARAM_INVALID);
        };
        if (!exists) {
            throw exception(REPORT_TARGET_NOT_EXISTS);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reviewReport(Long reportId, Integer action, String reason, String operator, Long auditorId) {
        if (action == null || (action != 1 && action != 2)) {
            throw exception(PARAM_INVALID);
        }
        RiskReportDO report = reportMapper.selectById(reportId);
        if (report == null) {
            throw exception(REPORT_NOT_EXISTS);
        }
        if (report.getStatus() == 2 || report.getStatus() == 3) {
            throw exception(RESOURCE_STATUS_INVALID); // 已终态
        }
        // 历史工单可能没有审批单，先补建，保证审批时间/驳回原因一定能落库
        if (auditService.getByBiz(AuditBizTypeEnum.REPORT.getType(), reportId) == null) {
            auditService.submit(AuditBizTypeEnum.REPORT.getType(), reportId, report.getReporterId(),
                    "举报：" + targetTypeName(report.getTargetType()),
                    reasonName(report.getTargetType(), report.getReason()));
        }
        if (action == 1) {
            auditService.approveByBiz(AuditBizTypeEnum.REPORT.getType(), reportId, auditorId, operator);
        } else {
            // 驳回必须写原因：由审计服务统一校验，这里不重复判空
            auditService.rejectByBiz(AuditBizTypeEnum.REPORT.getType(), reportId, reason, auditorId, operator);
        }
        RiskReportDO up = new RiskReportDO();
        up.setReportId(reportId);
        up.setStatus(action == 1 ? 2 : 3);
        reportMapper.updateById(up);
        if (action != 1) {
            return; // 驳回不动被举报内容
        }
        // 处置联动：查实即让被举报内容在用户端消失
        String takedownReason = "举报查实，内容已被平台下架（处理人:" + operator + "）";
        if (report.getTargetType() == TARGET_USER) {
            // 1 用户 → 拉黑账号（流水里带上操作人，管理端"查看"能看到是谁处理的）
            addBlacklist(report.getTargetId(), 3, "举报查实:" + operator,
                    SecurityFrameworkUtils.getLoginUserId(), operator);
        } else if (report.getTargetType() == TARGET_DEMAND) {
            demandService.takedownDemand(report.getTargetId(), takedownReason);
        } else if (report.getTargetType() == TARGET_GOODS) {
            goodsService.takedown(report.getTargetId(), takedownReason);
        } else if (report.getTargetType() == TARGET_POST) {
            momentPostService.takedown(report.getTargetId(), takedownReason);
        }
        // 违规扣分：扣的是内容作者，不是举报人
        Long ownerId = resolveContentOwner(report.getTargetType(), report.getTargetId());
        if (ownerId != null) {
            creditService.change(ownerId, -20, CreditService.BIZ_REPORT_CONFIRMED,
                    "发布内容经核实违规并下架");
        }
    }

    /** 被举报内容的作者；用户类举报直接就是目标 id */
    private Long resolveContentOwner(Integer targetType, Long targetId) {
        if (targetType == null || targetId == null) {
            return null;
        }
        if (targetType == TARGET_USER) {
            return targetId;
        }
        if (targetType == TARGET_GOODS) {
            var goods = goodsItemMapper.selectById(targetId);
            return goods == null ? null : goods.getSellerId();
        }
        if (targetType == TARGET_DEMAND) {
            var demand = mateDemandMapper.selectById(targetId);
            return demand == null ? null : demand.getPublisherId();
        }
        if (targetType == TARGET_POST) {
            var post = momentPostMapper.selectById(targetId);
            return post == null ? null : post.getUserId();
        }
        return null;
    }

    @Override
    public PageResult<RiskReportDO> pageReport(PageParam pageParam, Integer status) {
        return reportMapper.selectPage(pageParam, status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addBlacklist(Long userId, Integer type, String reason) {
        addBlacklist(userId, type, reason, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addBlacklist(Long userId, Integer type, String reason, Long operatorId, String operatorName) {
        blacklistMapper.insert(RiskBlacklistDO.builder()
                .userId(userId).type(type).reason(reason)
                .build());
        recordDisposition(userId, dispositionAction(type), reason, operatorId, operatorName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeBlacklist(Long userId) {
        removeBlacklist(userId, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeBlacklist(Long userId, Long operatorId, String operatorName) {
        blacklistMapper.delete(new LambdaQueryWrapper<RiskBlacklistDO>()
                .eq(RiskBlacklistDO::getUserId, userId));
        // 解封也要留痕：risk_blacklist 这一行被真删了，只有流水能证明"确实解封过"
        recordDisposition(userId, RiskDispositionDO.ACTION_UNBAN, "解除封禁", operatorId, operatorName);
    }


    @Override
    public CursorPage<RiskReportDO> myReports(Long reporterId, String cursor, Integer size) {
        int pageSize = size == null || size <= 0 ? 10 : Math.min(size, 50);
        Long beforeId = null;
        if (StrUtil.isNotBlank(cursor)) {
            try {
                beforeId = Long.valueOf(cursor);
            } catch (NumberFormatException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        List<RiskReportDO> rows = reportMapper.selectByReporterCursor(reporterId, beforeId, pageSize);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        // 驳回原因/审批时间来自审批单：用户能明确看到"为什么没通过"
        var tasks = auditService.mapByBiz(AuditBizTypeEnum.REPORT.getType(),
                rows.stream().map(RiskReportDO::getReportId).toList());
        for (RiskReportDO row : rows) {
            AuditTaskDO task = tasks.get(row.getReportId());
            if (task != null) {
                row.setRejectReason(task.getRejectReason());
                row.setAuditTime(task.getAuditTime());
            }
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getReportId()) : null;
        return new CursorPage<>(rows, nextCursor, hasMore);
    }

    private int dispositionAction(Integer blacklistType) {
        return switch (blacklistType == null ? 3 : blacklistType) {
            case 1 -> RiskDispositionDO.ACTION_LIMIT_SPEAK;
            case 2 -> RiskDispositionDO.ACTION_LIMIT_TRADE;
            default -> RiskDispositionDO.ACTION_BAN;
        };
    }

    /**
     * 处置流水落库。reason 超出列宽时截断，宁可少写几个字也不能让审计写入把整笔处置回滚。
     */
    private void recordDisposition(Long userId, int action, String reason, Long operatorId, String operatorName) {
        if (userId == null) {
            return;
        }
        dispositionMapper.insert(RiskDispositionDO.builder()
                .userId(userId)
                .action(action)
                .reason(StrUtil.maxLength(StrUtil.blankToDefault(reason, ""), 250))
                .operatorId(operatorId)
                .operatorName(StrUtil.maxLength(StrUtil.blankToDefault(operatorName, ""), 64))
                .build());
    }
}
