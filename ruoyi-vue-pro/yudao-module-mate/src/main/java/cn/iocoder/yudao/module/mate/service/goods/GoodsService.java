package cn.iocoder.yudao.module.mate.service.goods;

import cn.iocoder.yudao.module.mate.framework.web.CursorPage;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * M7 二手 Service。
 * 资金流：下单只锁货 → 3 分钟内必须付款 → 付款成功进入"待交付" → 卖家发货/线下交付 → 买家确认收货完成。
 * 未付款的订单超时自动关闭并把商品放回在售，避免"锁死商品"。
 */
public interface GoodsService {

    Long publish(Long sellerId, PublishCmd cmd);

    CursorPage<GoodsItem> list(ListCmd cmd);

    /** 详情（会累加浏览量）；viewerId 为空表示内部调用，不做可见性过滤 */
    GoodsItem get(Long goodsId, Long viewerId);

    /** 内部详情：审批/统计等场景不关心浏览者 */
    default GoodsItem get(Long goodsId) {
        return get(goodsId, null);
    }

    /**
     * 修改被驳回/待审批的闲置，并回到待审批。
     * 已通过的闲置不允许直接改（避免绕过审批改标题/价格），要改请下架后重新发布。
     */
    Long update(Long sellerId, Long goodsId, PublishCmd cmd);

    /** 管理端审批：action=1 通过（对外可见）/ 2 驳回（必填原因） */
    void review(Long goodsId, Integer action, String reason, Long auditorId, String auditorName);

    Integer offShelf(Long sellerId, Long goodsId);

    /** 平台强制下架（举报查实）：不校验归属，待支付订单一并关闭 */
    void takedown(Long goodsId, String reason);

    OrderResult createOrder(Long buyerId, Long goodsId, String idempotencyKey);

    /** 支付成功后由支付中心回调：待支付 → 已支付待交付 */
    OrderResult payOrder(Long userId, String orderNo, String payNo);

    /** 卖家发货/当面交付（旧签名：不填物流信息，按面交处理） */
    Integer ship(Long sellerId, String orderNo);

    /**
     * 卖家提交发货：快递必须给物流公司与运单号，面交不需要。
     * 成功即写 goods_order 物流字段 + 两条轨迹（已发货/已交付），并给对方发消息。
     */
    Integer ship(Long sellerId, String orderNo, ShipCmd cmd);

    /** 物流进度（仅买卖双方可见）；没有轨迹的历史订单按已支付时间补一条「待发货」 */
    List<TrackItem> listTracks(Long userId, String orderNo);

    /** 买家确认收货：商品置为已完成 */
    Integer receipt(Long buyerId, String orderNo);

    /** 买家主动取消（仅待支付可取消） */
    Integer cancel(Long buyerId, String orderNo, String reason);

    /** 定时任务：关闭超时未支付订单，返回关闭条数 */
    int closeTimeoutOrders();

    CursorPage<OrderItem> myOrders(Long userId, Integer role, Integer status, String cursor, int size);

    /** 待发货订单数（卖家「我卖出的」红点） */
    Long countToShip(Long sellerId);

    /** 订单详情（按主键），仅买卖双方可见 */
    OrderItem getOrder(Long userId, Long orderId);

    /** 订单详情（按单号），仅买卖双方可见 */
    OrderItem getOrderByNo(Long userId, String orderNo);

    /** 某卖家在售的商品（M5 主页复用，只取在售，不暴露已售/已下架） */
    List<GoodsItem> listOnSaleBySeller(Long sellerId, int limit);

    record PublishCmd(String title, String category, BigDecimal price, BigDecimal originalPrice,
                      String itemCondition, String cityCode, String description, List<String> images) {
    }

    record ListCmd(String category, String cityCode, String keyword, String sort, String cursor,
                   Integer size, Long mineUserId) {
    }

    record GoodsItem(Long goodsId, Long sellerId, String title, String category, BigDecimal price,
                     BigDecimal originalPrice, String itemCondition, String cityCode, String description,
                     List<String> images, Integer status, Integer auditStatus, String rejectReason,
                     LocalDateTime auditTime, Integer viewCount, LocalDateTime createTime) {
    }

    record OrderResult(String orderNo, Integer status, BigDecimal amount, LocalDateTime payDeadline) {
    }

    record OrderItem(Long orderId, String orderNo, Long goodsId, String itemTitle, String itemCover,
                     Long buyerId, String buyerName, Long sellerId, String sellerName,
                     BigDecimal amount, Integer status, Integer deliveryType, String deliveryTypeText,
                     String shipCompany, String trackingNo, LocalDateTime payDeadline, LocalDateTime paidAt,
                     LocalDateTime shippedAt, LocalDateTime receivedAt, LocalDateTime createTime) {
    }

    /** 发货入参：deliveryType=1 快递（company+trackingNo 必填）/ 2 面交 */
    record ShipCmd(Integer deliveryType, String shipCompany, String trackingNo) {
    }

    record TrackItem(Integer node, String title, String content, LocalDateTime happenTime) {
    }
}
