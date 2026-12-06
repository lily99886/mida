package cn.iocoder.yudao.module.mate.controller.v1.audit;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.framework.web.CursorResult;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 用户端 - 我的申请。审批状态口径统一，前端不必分别为闲置/实名/举报各写一套状态映射。
 */
@Tag(name = "用户端 - 我的申请")
@RestController
@RequestMapping("/api/v1/audit/tasks")
@Validated
public class AppAuditController {

    @Resource
    private AuditService auditService;

    public record AuditTaskVO(Long id, String bizType, Long bizId, String title, String detail,
                              Integer status, String rejectReason, LocalDateTime auditTime,
                              Integer submitCount, LocalDateTime createTime) {
    }

    @GetMapping
    @Operation(summary = "我的审批申请（可按业务类型过滤，游标翻页）")
    @RequireAuthLevel(1)
    public CommonResult<CursorResult<AuditTaskVO>> mine(@RequestParam(required = false) String bizType,
                                                        @RequestParam(required = false) String cursor,
                                                        @RequestParam(required = false, defaultValue = "10")
                                                        @Min(1) @Max(50) Integer size) {
        var page = auditService.pageMine(SecurityFrameworkUtils.getLoginUserId(), bizType, cursor, size);
        return success(CursorResult.of(new CursorPage<>(
                page.list().stream().map(t -> new AuditTaskVO(t.getId(), t.getBizType(), t.getBizId(),
                        t.getTitle(), t.getDetail(), t.getStatus(), t.getRejectReason(), t.getAuditTime(),
                        t.getSubmitCount(), t.getCreateTime())).toList(),
                page.nextCursor(), page.hasMore())));
    }
}
