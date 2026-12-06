package cn.iocoder.yudao.module.mate.controller.admin.risk;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskDispositionDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskEventDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.risk.RiskReportDO;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskDispositionMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskEventMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.risk.RiskReportMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.risk.ReportService;
import cn.iocoder.yudao.module.mate.service.risk.RiskService;
import cn.iocoder.yudao.module.mate.service.risk.SensitiveWordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 管理后台 - 风控
 *
 * <p>包路径 {@code controller.admin.**} 会被 {@code YudaoWebAutoConfiguration} 自动加上
 * {@code /admin-api} 前缀，因此实际地址是 {@code /admin-api/mate/risk/**}，与前端的调用契约一致。
 */
@Tag(name = "管理后台 - 风控")
@RestController
@RequestMapping("/mate/risk")
@Validated
public class AdminRiskController {

    @Resource
    private ReportService reportService;
    @Resource
    private RiskService riskService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private RiskEventMapper riskEventMapper;
    @Resource
    private RiskDispositionMapper dispositionMapper;
    @Resource
    private RiskReportMapper riskReportMapper;
    @Resource
    private AuditService auditService;

    @Schema(name = "AdminRiskReviewReqVO")
    public record ReviewReqVO(@NotNull Long reportId, @NotNull Integer action, String reason) {}
    public record BlacklistReqVO(@NotNull Long userId, Integer type, String reason) {}
    public record AuditCheckReqVO(String text) {}
    public record AddWordReqVO(@NotNull String word) {}
    public record ScoreReqVO(@NotNull Long userId, Integer scene, BigDecimal amount) {}

    @GetMapping("/report/page")
    @Operation(summary = "举报工单队列")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<PageResult<RiskReportDO>> reportPage(@Valid PageParam pageParam,
                                                             @RequestParam(required = false) Integer status) {
        PageResult<RiskReportDO> page = riskReportMapper.selectPage(pageParam, status);
        // 审批时间/驳回原因在统一审批单里，按当前页批量补齐
        var tasks = auditService.mapByBiz(AuditBizTypeEnum.REPORT.getType(),
                page.getList().stream().map(RiskReportDO::getReportId).toList());
        for (RiskReportDO row : page.getList()) {
            var task = tasks.get(row.getReportId());
            if (task != null) {
                row.setRejectReason(task.getRejectReason());
                row.setAuditTime(task.getAuditTime());
            }
        }
        return success(page);
    }

    @PutMapping("/report/review")
    @Operation(summary = "处置举报")
    @PreAuthorize("@ss.hasPermission('mate:risk:review')")
    public CommonResult<Boolean> review(@Valid @RequestBody ReviewReqVO reqVO) {
        reportService.reviewReport(reqVO.reportId(), reqVO.action(), reqVO.reason(),
                SecurityFrameworkUtils.getLoginUserNickname(), SecurityFrameworkUtils.getLoginUserId());
        return success(true);
    }

    @PostMapping("/blacklist/add")
    @Operation(summary = "加入黑名单")
    @PreAuthorize("@ss.hasPermission('mate:risk:blacklist')")
    public CommonResult<Boolean> addBlacklist(@Valid @RequestBody BlacklistReqVO reqVO) {
        reportService.addBlacklist(reqVO.userId(), reqVO.type() == null ? 3 : reqVO.type(), reqVO.reason(),
                SecurityFrameworkUtils.getLoginUserId(), SecurityFrameworkUtils.getLoginUserNickname());
        return success(true);
    }

    @DeleteMapping("/blacklist/remove")
    @Operation(summary = "移出黑名单")
    @PreAuthorize("@ss.hasPermission('mate:risk:blacklist')")
    public CommonResult<Boolean> removeBlacklist(@RequestParam Long userId) {
        reportService.removeBlacklist(userId,
                SecurityFrameworkUtils.getLoginUserId(), SecurityFrameworkUtils.getLoginUserNickname());
        return success(true);
    }

    @GetMapping("/disposition/list")
    @Operation(summary = "用户处置流水（谁在什么时候封禁/解封）")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<PageResult<RiskDispositionDO>> dispositionList(@Valid PageParam pageParam,
                                                                      @RequestParam Long userId) {
        return success(dispositionMapper.selectPageByUser(pageParam, userId));
    }

    @GetMapping("/event/list")
    @Operation(summary = "风险事件审计")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<List<RiskEventDO>> eventList(@RequestParam Long userId) {
        return success(riskEventMapper.selectListByUser(userId));
    }

    @GetMapping("/audit/dict-version")
    @Operation(summary = "敏感词库版本")
    @PreAuthorize("@ss.hasPermission('mate:risk:query')")
    public CommonResult<Map<String, Object>> dictVersion() {
        return success(Map.of("version", sensitiveWordService.getDictVersion(),
                "words", sensitiveWordService.getWordCount()));
    }

    @PostMapping("/audit/check")
    @Operation(summary = "敏感词命中测试")
    @PreAuthorize("@ss.hasPermission('mate:risk:audit')")
    public CommonResult<SensitiveWordService.AuditResult> auditCheck(@RequestBody AuditCheckReqVO reqVO) {
        return success(sensitiveWordService.match(reqVO.text()));
    }

    @PostMapping("/audit/reload")
    @Operation(summary = "热加载新增敏感词")
    @PreAuthorize("@ss.hasPermission('mate:risk:audit')")
    public CommonResult<Integer> addWord(@Valid @RequestBody AddWordReqVO reqVO) {
        sensitiveWordService.addWord(reqVO.word());
        return success(sensitiveWordService.getDictVersion());
    }

    @PostMapping("/score")
    @Operation(summary = "风险评分(供转账准入/测试)")
    @PreAuthorize("@ss.hasPermission('mate:risk:score')")
    public CommonResult<RiskService.RiskResult> score(@Valid @RequestBody ScoreReqVO reqVO) {
        return success(riskService.evaluate(reqVO.userId(), reqVO.scene(), reqVO.amount()));
    }
}
