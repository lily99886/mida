package cn.iocoder.yudao.module.mate.controller.admin.match;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.match.MateDemandDO;
import cn.iocoder.yudao.module.mate.dal.mysql.match.MateDemandMapper;
import cn.iocoder.yudao.module.mate.service.match.DemandService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 后台需求审核。包路径 controller.admin → 自动加 /admin-api 前缀。
 */
@Tag(name = "管理后台 - 需求审核")
@RestController
@RequestMapping("/mate/demand")
@Validated
public class AdminDemandController {

    @Resource
    private MateDemandMapper demandMapper;
    @Resource
    private DemandService demandService;

    @Schema(name = "AdminDemandReviewReqVO")
    public record ReviewReqVO(@NotNull Long demandId, @NotNull Integer action,
                              @Size(max = 255) String reason) {}

    @GetMapping("/page")
    @Operation(summary = "需求审核队列")
    @PreAuthorize("@ss.hasPermission('mate:demand:query')")
    public CommonResult<PageResult<MateDemandDO>> page(@Valid PageParam pageParam,
                                                       @RequestParam(value = "status", required = false) Integer status) {
        return success(demandMapper.selectPage(pageParam, null, null, status));
    }

    @PutMapping("/review")
    @Operation(summary = "审核需求(通过/驳回，驳回必填原因)")
    @PreAuthorize("@ss.hasPermission('mate:demand:review')")
    public CommonResult<Boolean> review(@Valid @RequestBody ReviewReqVO reqVO) {
        demandService.reviewDemand(reqVO.demandId(), reqVO.action(), reqVO.reason(),
                SecurityFrameworkUtils.getLoginUserId(), "管理员");
        return success(true);
    }
}
