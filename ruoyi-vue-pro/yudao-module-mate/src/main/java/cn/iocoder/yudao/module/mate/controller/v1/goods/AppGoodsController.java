package cn.iocoder.yudao.module.mate.controller.v1.goods;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.mate.dal.dataobject.auth.SysUserDO;
import cn.iocoder.yudao.module.mate.framework.auth.RequireAuthLevel;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.framework.web.CursorResult;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

/**
 * M7 二手接口 #65 / #66 / #67 / #68。
 * 发布字段与前端表单一一对应：标题/售价/原价/分类/成色/交易城市/说明/图片；
 * 图片可为空（无图降级为纯文字卡），不再因为没传 images 就拒发。
 */
@Tag(name = "用户端 - 二手交易")
@RestController
@RequestMapping("/api/v1/goods")
@Validated
public class AppGoodsController {

    @Resource
    private GoodsService goodsService;
    @Resource
    private AuthService authService;

    @Schema(name = "GoodsPublishReqVO")
    public record PublishReqVO(@NotBlank @Size(max = 60) String title,
                               @NotBlank @Size(max = 16) String category,
                               @NotNull @DecimalMin("0.01") BigDecimal price,
                               BigDecimal originalPrice,
                               @Size(max = 16) String condition,
                               @Size(max = 12) String cityCode,
                               @Size(max = 1000) String description,
                               String imageUrl,
                               List<String> images) {
    }

    @Schema(name = "GoodsPublishRespVO")
    public record PublishRespVO(Long goodsId, Integer status, Integer auditStatus) {
    }

    @Schema(name = "GoodsDetailVO")
    public record GoodsVO(Long goodsId, Long sellerId, String title, String category, BigDecimal price,
                          BigDecimal originalPrice, String condition, String cityCode, String description,
                          List<String> images, Integer status, Integer auditStatus, String rejectReason,
                          LocalDateTime auditTime, Integer viewCount, LocalDateTime createTime) {
    }

    public record SellerVO(Long userId, String nickname, Integer authLevel, Integer schoolId, Integer creditScore) {
    }

    @Schema(name = "GoodsDetailRespVO")
    public record DetailRespVO(GoodsVO goods, SellerVO seller) {
    }

    public record OffRespVO(Integer status) {
    }

    public record CreateOrderRespVO(String orderNo, Integer status, BigDecimal amount, LocalDateTime payDeadline) {
    }

    @PostMapping
    @Operation(summary = "挂售二手（需 L2 实名认证）")
    @RequireAuthLevel(2)
    public CommonResult<PublishRespVO> publish(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                               @Valid @RequestBody PublishReqVO reqVO) {
        // imageUrl 是前端单图字段、images 是多图字段，合并后统一入库
        List<String> images = reqVO.images() == null ? List.of() : reqVO.images();
        if (images.isEmpty() && reqVO.imageUrl() != null && !reqVO.imageUrl().isBlank()) {
            images = List.of(reqVO.imageUrl().trim());
        }
        Long goodsId = goodsService.publish(getLoginUserId(), new GoodsService.PublishCmd(
                reqVO.title(), reqVO.category(), reqVO.price(), reqVO.originalPrice(),
                reqVO.condition(), reqVO.cityCode(), reqVO.description(), images));
        // status=0 在售；auditStatus=0 待审批——发布成功但还没对外展示
        return success(new PublishRespVO(goodsId, 0, 0));
    }

    @GetMapping
    @Operation(summary = "二手列表（分类/城市/关键字 + 排序 + 游标；mine=1 只看自己的）")
    @RequireAuthLevel(1)
    public CommonResult<CursorResult<GoodsVO>> list(@RequestParam(required = false) String category,
                                                    @RequestParam(required = false) String cityCode,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) String sort,
                                                    @RequestParam(required = false) Integer mine,
                                                    @RequestParam(required = false) String cursor,
                                                    @RequestParam(required = false, defaultValue = "20") Integer size) {
        Long mineUserId = Integer.valueOf(1).equals(mine) ? getLoginUserId() : null;
        CursorPage<GoodsService.GoodsItem> page = goodsService.list(new GoodsService.ListCmd(
                category, cityCode, keyword, sort, cursor, size, mineUserId));
        List<GoodsVO> list = page.list().stream().map(AppGoodsController::toVO).toList();
        return success(new CursorResult<>(list, page.nextCursor(), page.hasMore()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "二手详情 + 卖家名片")
    @RequireAuthLevel(1)
    public CommonResult<DetailRespVO> get(@PathVariable("id") Long id) {
        GoodsService.GoodsItem goods = goodsService.get(id, getLoginUserId());
        SysUserDO seller = authService.getUser(goods.sellerId());
        SellerVO sellerVO = seller == null ? null : new SellerVO(seller.getUserId(), seller.getNickname(),
                seller.getAuthLevel(), seller.getSchoolId(), seller.getCreditScore());
        return success(new DetailRespVO(toVO(goods), sellerVO));
    }

    @PutMapping("/{id}")
    @Operation(summary = "修改被驳回/待审批的闲置，并重新提交审批（需 L2）")
    @RequireAuthLevel(2)
    public CommonResult<PublishRespVO> update(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                              @PathVariable("id") Long id,
                                              @Valid @RequestBody PublishReqVO reqVO) {
        List<String> images = reqVO.images() == null ? List.of() : reqVO.images();
        if (images.isEmpty() && reqVO.imageUrl() != null && !reqVO.imageUrl().isBlank()) {
            images = List.of(reqVO.imageUrl().trim());
        }
        goodsService.update(getLoginUserId(), id, new GoodsService.PublishCmd(
                reqVO.title(), reqVO.category(), reqVO.price(), reqVO.originalPrice(),
                reqVO.condition(), reqVO.cityCode(), reqVO.description(), images));
        return success(new PublishRespVO(id, 0, 0));
    }

    @PatchMapping("/{id}/off")
    @Operation(summary = "下架（仅卖家，需 L2）")
    @RequireAuthLevel(2)
    public CommonResult<OffRespVO> offShelf(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                            @PathVariable("id") Long id) {
        return success(new OffRespVO(goodsService.offShelf(getLoginUserId(), id)));
    }

    @PostMapping("/{id}/orders")
    @Operation(summary = "二手下单（需 L2，乐观锁防重复，3 分钟内需完成支付）")
    @RequireAuthLevel(2)
    public CommonResult<CreateOrderRespVO> createOrder(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                                       @PathVariable("id") Long goodsId) {
        GoodsService.OrderResult result = goodsService.createOrder(getLoginUserId(), goodsId, idempotencyKey);
        return success(new CreateOrderRespVO(result.orderNo(), result.status(), result.amount(),
                result.payDeadline()));
    }

    private static GoodsVO toVO(GoodsService.GoodsItem item) {
        return new GoodsVO(item.goodsId(), item.sellerId(), item.title(), item.category(), item.price(),
                item.originalPrice(), item.itemCondition(), item.cityCode(), item.description(),
                item.images(), item.status(), item.auditStatus(), item.rejectReason(), item.auditTime(),
                item.viewCount(), item.createTime());
    }
}
