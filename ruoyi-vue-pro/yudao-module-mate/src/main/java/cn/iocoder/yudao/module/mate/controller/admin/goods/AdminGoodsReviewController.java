package cn.iocoder.yudao.module.mate.controller.admin.goods;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.mate.dal.dataobject.audit.AuditTaskDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.enums.audit.AuditBizTypeEnum;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 管理后台 - 闲置发布审批。
 *
 * <p>包路径 controller.admin.** 自动加 /admin-api 前缀，实际地址 /admin-api/mate/goods/**。
 * 审批动作复用统一审批单：通过/驳回都写审批时间与审批人，驳回必填原因（服务层强制）。
 * 审批结果同时落到 goods_item.audit_status，列表 SQL 才能直接过滤"对外可见"。
 */
@Tag(name = "管理后台 - 闲置审批")
@RestController
@RequestMapping("/mate/goods")
@Validated
public class AdminGoodsReviewController {

    @Resource
    private GoodsService goodsService;
    @Resource
    private GoodsItemMapper goodsItemMapper;
    @Resource
    private AuditService auditService;

    @Schema(name = "AdminGoodsReviewReqVO")
    public record ReviewReqVO(@NotNull Long goodsId, @NotNull Integer action, String reason) {
    }

    @Schema(name = "AdminGoodsReviewItemVO")
    public record GoodsReviewVO(Long goodsId, Long sellerId, String title, String category, BigDecimal price,
                                String condition, String cityCode, String description, List<String> images,
                                Integer status, Integer auditStatus, String rejectReason, LocalDateTime auditTime,
                                String auditorName, Integer submitCount, LocalDateTime createTime) {
    }

    @GetMapping("/review/page")
    @Operation(summary = "闲置审批队列（auditStatus=0 待审批 / 1 已通过 / 2 已驳回）")
    @PreAuthorize("@ss.hasPermission('mate:goods:query')")
    public CommonResult<PageResult<GoodsReviewVO>> page(@Valid PageParam pageParam,
                                                        @RequestParam(value = "auditStatus", required = false) Integer auditStatus) {
        PageResult<GoodsItemDO> page = goodsItemMapper.selectReviewPage(pageParam, auditStatus);
        List<Long> goodsIds = page.getList().stream().map(GoodsItemDO::getGoodsId).toList();
        Map<Long, AuditTaskDO> tasks = auditService.mapByBiz(AuditBizTypeEnum.GOODS.getType(), goodsIds);
        List<GoodsReviewVO> list = page.getList().stream().map(g -> {
            AuditTaskDO task = tasks.get(g.getGoodsId());
            return new GoodsReviewVO(g.getGoodsId(), g.getSellerId(), g.getTitle(), g.getCategory(),
                    g.getPrice(), g.getItemCondition(), g.getCityCode(), g.getDescription(), g.getImages(),
                    g.getStatus(), g.getAuditStatus(),
                    task == null ? null : task.getRejectReason(),
                    task == null ? null : task.getAuditTime(),
                    task == null ? null : task.getAuditorName(),
                    task == null ? null : task.getSubmitCount(),
                    g.getCreateTime());
        }).toList();
        return success(new PageResult<>(list, page.getTotal()));
    }

    @PutMapping("/review")
    @Operation(summary = "审批闲置：action=1 通过（对外可见）/ 2 驳回（必填 reason）")
    @PreAuthorize("@ss.hasPermission('mate:goods:review')")
    public CommonResult<Boolean> review(@Valid @RequestBody ReviewReqVO reqVO) {
        goodsService.review(reqVO.goodsId(), reqVO.action(), reqVO.reason(),
                SecurityFrameworkUtils.getLoginUserId(), SecurityFrameworkUtils.getLoginUserNickname());
        return success(true);
    }
}
