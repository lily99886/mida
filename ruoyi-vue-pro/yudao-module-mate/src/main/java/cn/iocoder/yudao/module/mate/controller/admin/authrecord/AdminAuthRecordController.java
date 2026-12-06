package cn.iocoder.yudao.module.mate.controller.admin.authrecord;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.AuthRecordDO;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.AuthRecordMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 管理后台 - 认证审核
 *
 * <p>包路径 {@code controller.admin.**} 会被 {@code YudaoWebAutoConfiguration} 自动加上
 * {@code /admin-api} 前缀，因此实际地址是 {@code /admin-api/mate/auth-record/**}，与前端的调用契约一致。
 */
@Tag(name = "管理后台 - 认证审核")
@RestController
@RequestMapping("/mate/auth-record")
@Validated
public class AdminAuthRecordController {

    @Resource
    private AuthService authService;
    @Resource
    private AuthRecordMapper authRecordMapper;
    @Resource
    private AuditService auditService;

    @Schema(name = "AdminAuthRecordReviewReqVO")
    public record ReviewReqVO(@NotNull Long recordId, @NotNull Integer action, String reason, Integer schoolId) {}

    @GetMapping("/page")
    @Operation(summary = "认证审核队列")
    @PreAuthorize("@ss.hasPermission('mate:auth-record:query')")
    public CommonResult<PageResult<AuthRecordDO>> page(@Valid PageParam pageParam,
                                                       @RequestParam(value = "verifyResult", required = false) Integer verifyResult) {
        PageResult<AuthRecordDO> page = authRecordMapper.selectPage(pageParam, verifyResult);
        // 审批时间与驳回原因存在统一审批单里，按当前页批量补齐，管理端表格直接展示
        var tasks = auditService.mapByBiz(AuditBizTypeEnum.AUTH.getType(),
                page.getList().stream().map(AuthRecordDO::getRecordId).toList());
        for (AuthRecordDO row : page.getList()) {
            var task = tasks.get(row.getRecordId());
            if (task != null) {
                row.setRejectReason(task.getRejectReason());
                row.setAuditTime(task.getAuditTime());
            }
        }
        return success(page);
    }

    @PutMapping("/review")
    @Operation(summary = "审核认证记录(通过/驳回)")
    @PreAuthorize("@ss.hasPermission('mate:auth-record:review')")
    public CommonResult<Boolean> review(@Valid @RequestBody ReviewReqVO reqVO) {
        String operator = SecurityFrameworkUtils.getLoginUserNickname();
        authService.reviewAuthRecord(reqVO.recordId(), reqVO.action(), reqVO.reason(), operator,
                SecurityFrameworkUtils.getLoginUserId(), reqVO.schoolId());
        return success(true);
    }
}
