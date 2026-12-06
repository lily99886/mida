package cn.iocoder.yudao.module.mate.dal.dataobject.goods;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * M7 二手订单 DO。无资金托管：只记录成交事实，付款在线下完成。
 */
@TableName("goods_order")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoodsOrderDO extends BaseDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long orderId;
    private String orderNo;
    private Long goodsId;
    private Long buyerId;
    private Long sellerId;
    private BigDecimal amount;
    /** 0待支付1已支付待交付2已完成3已取消4已超时关闭，见 GoodsOrderStatusEnum */
    private Integer status;
    /** 支付截止时间：下单后 3 分钟，超时由定时任务关闭 */
    private LocalDateTime payDeadline;
    private String payNo;
    private LocalDateTime paidAt;
    /** 1快递 2面交，见 GoodsDeliveryTypeEnum；未发货时为 null */
    private Integer deliveryType;
    private String shipCompany;
    private String trackingNo;
    /** 卖家发货时间：列表/详情直接读，明细节点见 goods_order_track */
    private LocalDateTime shippedAt;
    /** 买家确认收货时间 */
    private LocalDateTime receivedAt;
    private String cancelReason;
    private LocalDateTime finishedAt;
}
