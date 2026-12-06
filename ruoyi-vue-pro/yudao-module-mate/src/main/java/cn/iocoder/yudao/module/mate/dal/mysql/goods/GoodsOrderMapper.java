package cn.iocoder.yudao.module.mate.dal.mysql.goods;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface GoodsOrderMapper extends BaseMapperX<GoodsOrderDO> {

    default GoodsOrderDO selectByNo(String orderNo) {
        return selectOne(new LambdaQueryWrapperX<GoodsOrderDO>()
                .eq(GoodsOrderDO::getOrderNo, orderNo));
    }

    /** 该买家对该商品是否有过订单（二手卡片归属校验：买家可发卡） */
    default Long countByGoodsAndBuyer(Long goodsId, Long buyerId) {
        return selectCount(new LambdaQueryWrapperX<GoodsOrderDO>()
                .eq(GoodsOrderDO::getGoodsId, goodsId)
                .eq(GoodsOrderDO::getBuyerId, buyerId));
    }

    /** role=1 买入（buyer），2 卖出（seller）；status 非空时按订单状态过滤（卖家"待发货"视图用） */
    default List<GoodsOrderDO> selectMyOrders(Long userId, Integer role, Integer status, Long beforeId, int limit) {
        LambdaQueryWrapperX<GoodsOrderDO> wrapper = new LambdaQueryWrapperX<>();
        if (Integer.valueOf(2).equals(role)) {
            wrapper.eq(GoodsOrderDO::getSellerId, userId);
        } else {
            wrapper.eq(GoodsOrderDO::getBuyerId, userId);
        }
        wrapper.eqIfPresent(GoodsOrderDO::getStatus, status);
        wrapper.ltIfPresent(GoodsOrderDO::getOrderId, beforeId);
        return selectListLimitN(wrapper.orderByDesc(GoodsOrderDO::getOrderId), limit);
    }

    /** 待发货数量：卖家列表页红点用，只数已付款未发货的 */
    default Long countToShip(Long sellerId) {
        return selectCount(new LambdaQueryWrapperX<GoodsOrderDO>()
                .eq(GoodsOrderDO::getSellerId, sellerId)
                .eq(GoodsOrderDO::getStatus, 1));
    }

    /** 状态机 CAS：待支付 -> 已支付待交付。0 行说明不是待支付（已支付/已取消/已超时） */
    @Update("UPDATE goods_order SET status = 1, pay_no = #{payNo}, paid_at = NOW(), update_time = NOW() "
            + "WHERE order_id = #{orderId} AND status = 0 AND deleted = b'0'")
    int markPaid(@Param("orderId") Long orderId, @Param("payNo") String payNo);

    /** 已支付待交付 -> 已发货：同时落交付方式与物流信息，后续进度条按这些字段渲染 */
    @Update("UPDATE goods_order SET status = 5, delivery_type = #{deliveryType}, "
            + "ship_company = #{shipCompany}, tracking_no = #{trackingNo}, shipped_at = NOW(), update_time = NOW() "
            + "WHERE order_id = #{orderId} AND status = 1 AND deleted = b'0'")
    int markShipped(@Param("orderId") Long orderId, @Param("deliveryType") Integer deliveryType,
                    @Param("shipCompany") String shipCompany, @Param("trackingNo") String trackingNo);

    /** 待交付/已发货 -> 已完成 */
    @Update("UPDATE goods_order SET status = 2, received_at = NOW(), finished_at = NOW(), update_time = NOW() "
            + "WHERE order_id = #{orderId} AND status IN (1, 5) AND deleted = b'0'")
    int complete(@Param("orderId") Long orderId);

    /** 只有待支付能主动取消：已支付的必须走收货，避免"付了钱又取消"产生退款口子 */
    @Update("UPDATE goods_order SET status = 3, cancel_reason = #{reason}, finished_at = NOW(), update_time = NOW() "
            + "WHERE order_id = #{orderId} AND status = 0 AND deleted = b'0'")
    int cancel(@Param("orderId") Long orderId, @Param("reason") String reason);

    /** 超时关闭：待支付且已过截止时间 */
    @Update("UPDATE goods_order SET status = 4, cancel_reason = '支付超时', finished_at = NOW(), update_time = NOW() "
            + "WHERE order_id = #{orderId} AND status = 0 AND deleted = b'0'")
    int closeTimeout(@Param("orderId") Long orderId);

    /** 定时任务扫描候选：待支付且已过截止时间 */
    default List<GoodsOrderDO> selectTimeoutCandidates(LocalDateTime now, int limit) {
        return selectListLimitN(new LambdaQueryWrapperX<GoodsOrderDO>()
                .eq(GoodsOrderDO::getStatus, 0)
                .isNotNull(GoodsOrderDO::getPayDeadline)
                .lt(GoodsOrderDO::getPayDeadline, now)
                .orderByAsc(GoodsOrderDO::getOrderId), limit);
    }

    /** 某商品下所有待支付订单（平台下架时一并关闭） */
    default List<GoodsOrderDO> selectWaitingByGoods(Long goodsId) {
        return selectList(new LambdaQueryWrapperX<GoodsOrderDO>()
                .eq(GoodsOrderDO::getGoodsId, goodsId)
                .eq(GoodsOrderDO::getStatus, 0));
    }
}
