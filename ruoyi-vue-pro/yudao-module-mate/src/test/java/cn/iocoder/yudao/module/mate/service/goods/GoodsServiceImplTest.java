package cn.iocoder.yudao.module.mate.service.goods;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsItemDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderTrackDO;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsItemMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.auth.SysUserMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderTrackMapper;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsTrackNodeEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsOrderStatusEnum;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsStatusEnum;
import cn.iocoder.yudao.module.mate.event.GoodsSoldEvent;
import cn.iocoder.yudao.module.mate.service.audit.AuditService;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.service.risk.SensitiveWordService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.mockito.ArgumentCaptor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * M7 关键约束单测：
 * 未 L3 挂售 1003、买自己 1004、重复下单 2002、乐观锁抢不到 2002、非法跃迁 2002，
 * 以及接入支付后的"待支付 → 已支付 → 已完成"状态机。
 */
@ExtendWith(MockitoExtension.class)
class GoodsServiceImplTest {

    private static final Long SELLER = 21L;
    private static final Long BUYER = 22L;
    private static final Long GOODS_ID = 7001L;
    private static final Long ORDER_ID = 8001L;

    @Mock
    private GoodsItemMapper goodsItemMapper;
    @Mock
    private GoodsOrderMapper goodsOrderMapper;
    @Mock
    private GoodsOrderTrackMapper goodsOrderTrackMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private GoodsOrderNotifier goodsOrderNotifier;
    @Mock
    private AuthService authService;
    @Mock
    private SensitiveWordService sensitiveWordService;
    @Mock
    private AuditService auditService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private GoodsServiceImpl goodsService;

    private GoodsItemDO goods(int status, int version) {
        return GoodsItemDO.builder().goodsId(GOODS_ID).sellerId(SELLER).title("二手自行车")
                .category("其他").price(new BigDecimal("120.00")).images(List.of("k1.jpg"))
                .status(status).auditStatus(1).version(version).build();
    }

    private GoodsItemDO pendingGoods() {
        return GoodsItemDO.builder().goodsId(GOODS_ID).sellerId(SELLER).title("待审批自行车")
                .category("其他").price(new BigDecimal("120.00")).images(List.of("k1.jpg"))
                .status(0).auditStatus(0).version(0).build();
    }

    private GoodsService.PublishCmd publishCmd() {
        return new GoodsService.PublishCmd("二手自行车", "其他", new BigDecimal("120.00"),
                new BigDecimal("299.00"), "九成新", "513401", "骑了半年，车况良好", List.of("k1.jpg"));
    }

    @Test
    void publishRequiresL2() {
        // 实名（L2）通过就能发布闲置；只有手机号（L1）时仍然拦下
        when(authService.getAuthLevel(SELLER)).thenReturn(1);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.publish(SELLER, publishCmd()));

        assertEquals(1003, ex.getCode());
        verify(goodsItemMapper, never()).insert(any(GoodsItemDO.class));
    }

    @Test
    void l2SellerCanPublish() {
        when(authService.getAuthLevel(SELLER)).thenReturn(2);
        lenient().when(sensitiveWordService.match(anyString()))
                .thenReturn(new SensitiveWordService.AuditResult(SensitiveWordService.AuditResult.PASS, List.of(), 1));
        lenient().when(goodsItemMapper.insert(any(GoodsItemDO.class))).thenAnswer(invocation -> {
            GoodsItemDO goods = invocation.getArgument(0);
            goods.setGoodsId(1L);
            return 1;
        });

        goodsService.publish(SELLER, publishCmd());

        ArgumentCaptor<GoodsItemDO> captor = ArgumentCaptor.forClass(GoodsItemDO.class);
        verify(goodsItemMapper).insert(captor.capture());
        // 发布即待审批：审批通过前列表/详情/下单都不放行
        assertEquals(0, captor.getValue().getAuditStatus());
        verify(auditService).submit(eq("goods"), anyLong(), eq(SELLER), anyString(), anyString());
    }

    @Test
    void pendingGoodsCannotBeOrdered() {
        when(authService.getAuthLevel(BUYER)).thenReturn(2);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(pendingGoods());

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.createOrder(BUYER, GOODS_ID, "key-pending"));

        assertEquals(2002, ex.getCode());
        verify(goodsItemMapper, never()).lock(anyLong(), any());
    }

    @Test
    void pendingGoodsDetailHiddenFromOthers() {
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(pendingGoods());

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.get(GOODS_ID, BUYER));
        assertEquals(1004, ex.getCode());
        // 卖家自己能看：用于「我的二手」里展示审批状态
        assertNotNull(goodsService.get(GOODS_ID, SELLER));
    }

    @Test
    void rejectedGoodsResubmitClearsAuditState() {
        when(authService.getAuthLevel(SELLER)).thenReturn(2);
        lenient().when(sensitiveWordService.match(anyString()))
                .thenReturn(new SensitiveWordService.AuditResult(SensitiveWordService.AuditResult.PASS, List.of(), 1));
        GoodsItemDO rejected = pendingGoods();
        rejected.setAuditStatus(2);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(rejected);

        goodsService.update(SELLER, GOODS_ID, publishCmd());

        ArgumentCaptor<GoodsItemDO> captor = ArgumentCaptor.forClass(GoodsItemDO.class);
        verify(goodsItemMapper).updateById(captor.capture());
        assertEquals(0, captor.getValue().getAuditStatus());
        verify(auditService).resubmitByBiz("goods", GOODS_ID);
    }

    @Test
    void cannotBuyOwnGoods() {
        when(authService.getAuthLevel(SELLER)).thenReturn(3);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(0, 0));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.createOrder(SELLER, GOODS_ID, "key-1"));

        assertEquals(1004, ex.getCode());
        verify(goodsItemMapper, never()).lock(anyLong(), any());
    }

    @Test
    void buyerWithActiveOrderCanStillOrder() {
        // B-10 决策：完全放开"买家只能一个进行中订单"；防刷单由商品乐观锁承担
        when(authService.getAuthLevel(BUYER)).thenReturn(2);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(0, 0));
        when(goodsOrderMapper.selectByNo(anyString())).thenReturn(null);
        when(goodsItemMapper.lock(GOODS_ID, 0)).thenReturn(1);
        lenient().when(goodsOrderMapper.insert(any(GoodsOrderDO.class))).thenReturn(1);

        GoodsService.OrderResult result = goodsService.createOrder(BUYER, GOODS_ID, "key-2");

        assertEquals(GoodsOrderStatusEnum.WAIT_PAY.getStatus(), result.status());
        verify(goodsOrderMapper).insert(any(GoodsOrderDO.class));
    }

    @Test
    void optimisticLockFailureMeansSoldOut() {
        when(authService.getAuthLevel(BUYER)).thenReturn(2);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(0, 3));
        when(goodsOrderMapper.selectByNo(anyString())).thenReturn(null);
        when(goodsItemMapper.lock(GOODS_ID, 3)).thenReturn(0); // 别人先改过 version

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.createOrder(BUYER, GOODS_ID, "key-3"));

        assertEquals(2002, ex.getCode());
        verify(goodsOrderMapper, never()).insert(any(GoodsOrderDO.class));
    }

    @Test
    void createOrderStartsFromWaitPayWithDeadline() {
        when(authService.getAuthLevel(BUYER)).thenReturn(2);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(0, 0));
        when(goodsOrderMapper.selectByNo(anyString())).thenReturn(null);
        when(goodsItemMapper.lock(GOODS_ID, 0)).thenReturn(1);
        lenient().when(goodsOrderMapper.insert(any(GoodsOrderDO.class))).thenReturn(1);

        GoodsService.OrderResult result = goodsService.createOrder(BUYER, GOODS_ID, "key-4");

        // 下单只锁货不扣款：状态必须是待支付，且带 3 分钟支付截止时间
        assertEquals(GoodsOrderStatusEnum.WAIT_PAY.getStatus(), result.status());
        assertTrue(result.orderNo().startsWith("G"));
        assertNotNull(result.payDeadline());
        assertTrue(result.payDeadline().isAfter(LocalDateTime.now()));
    }

    @Test
    void receiptRejectedWhenOrderCancelled() {
        GoodsOrderDO cancelled = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-1").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.CANCELLED.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-1")).thenReturn(cancelled);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.receipt(BUYER, "G-1"));

        assertEquals(2002, ex.getCode());
    }

    @Test
    void receiptCompletesGoodsAndPublishesEvent() {
        GoodsOrderDO paid = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-2").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.PAID.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-2")).thenReturn(paid);
        when(goodsOrderMapper.complete(ORDER_ID)).thenReturn(1);
        when(goodsItemMapper.markSold(GOODS_ID)).thenReturn(1);

        assertEquals(GoodsOrderStatusEnum.COMPLETED.getStatus(), goodsService.receipt(BUYER, "G-2"));
        verify(eventPublisher).publishEvent(any(GoodsSoldEvent.class));
    }

    @Test
    void payRejectedWhenOrderAlreadyClosed() {
        // 超时关闭后再支付必须被拒（5004 已超时），否则会出现"钱扣了但货放回在售"
        GoodsOrderDO timeout = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-3").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.TIMEOUT.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-3")).thenReturn(timeout);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.payOrder(BUYER, "G-3", "P-1"));

        assertEquals(5004, ex.getCode());
    }

    @Test
    void payRejectedWhenOrderAlreadyPaid() {
        // 重复支付要挡住：已支付订单再付一次必须 5005，不能重复扣款
        GoodsOrderDO paid = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-4").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.PAID.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-4")).thenReturn(paid);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.payOrder(BUYER, "G-4", "P-2"));

        assertEquals(5005, ex.getCode());
    }

    @Test
    void statusMachineRejectsIllegalTransition() {
        // 已下架不能直接变已完成；已取消订单不能变已完成
        assertEquals(false, GoodsStatusEnum.canTransition(GoodsStatusEnum.OFF.getStatus(),
                GoodsStatusEnum.SOLD.getStatus()));
        assertEquals(true, GoodsStatusEnum.canTransition(GoodsStatusEnum.ON_SALE.getStatus(),
                GoodsStatusEnum.LOCKED.getStatus()));
        assertEquals(false, GoodsOrderStatusEnum.canTransition(GoodsOrderStatusEnum.CANCELLED.getStatus(),
                GoodsOrderStatusEnum.COMPLETED.getStatus()));
        // 待支付可以取消/超时，但不能跳过支付直接完成
        assertEquals(true, GoodsOrderStatusEnum.canTransition(GoodsOrderStatusEnum.WAIT_PAY.getStatus(),
                GoodsOrderStatusEnum.CANCELLED.getStatus()));
        assertEquals(false, GoodsOrderStatusEnum.canTransition(GoodsOrderStatusEnum.WAIT_PAY.getStatus(),
                GoodsOrderStatusEnum.COMPLETED.getStatus()));
    }

    private GoodsOrderDO paidOrder(String orderNo) {
        return GoodsOrderDO.builder().orderId(ORDER_ID).orderNo(orderNo).goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.PAID.getStatus()).build();
    }

    @Test
    void shopExpressRequiresCompanyAndTrackingNo() {
        // 快递没有单号，买家根本无处查件，必须直接拒掉而不是发一条"已发货"空消息
        when(goodsOrderMapper.selectByNo("G-S1")).thenReturn(paidOrder("G-S1"));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.ship(SELLER, "G-S1", new GoodsService.ShipCmd(1, "顺丰速运", " ")));

        assertEquals(1001, ex.getCode());
        verify(goodsOrderMapper, never()).markShipped(anyLong(), any(), anyString(), anyString());
    }

    @Test
    void shopExpressWritesLogisticsAndNotifiesBuyer() {
        when(goodsOrderMapper.selectByNo("G-S2")).thenReturn(paidOrder("G-S2"));
        when(goodsOrderMapper.markShipped(eq(ORDER_ID), eq(1), eq("顺丰速运"), eq("SF123456")))
                .thenReturn(1);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(1, 0));

        Integer status = goodsService.ship(SELLER, "G-S2",
                new GoodsService.ShipCmd(1, "顺丰速运", "SF123456"));

        assertEquals(GoodsOrderStatusEnum.DELIVERED.getStatus(), status);
        ArgumentCaptor<GoodsOrderTrackDO> captor = ArgumentCaptor.forClass(GoodsOrderTrackDO.class);
        verify(goodsOrderTrackMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        // 快递要落「已发货」「运输中」两个节点，面交只有「已发货」
        assertEquals(java.util.List.of(GoodsTrackNodeEnum.SHIPPED.getNode(), GoodsTrackNodeEnum.IN_TRANSIT.getNode()),
                captor.getAllValues().stream().map(GoodsOrderTrackDO::getNode).toList());
        verify(goodsOrderNotifier).notifyEvent(eq(SELLER), eq(BUYER), org.mockito.ArgumentMatchers.contains("SF123456"),
                eq("goods-shipped-G-S2"));
    }

    @Test
    void shopFaceToFaceNeedsNoTracking() {
        when(goodsOrderMapper.selectByNo("G-S3")).thenReturn(paidOrder("G-S3"));
        when(goodsOrderMapper.markShipped(eq(ORDER_ID), eq(2), any(), any())).thenReturn(1);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(1, 0));

        assertEquals(GoodsOrderStatusEnum.DELIVERED.getStatus(),
                goodsService.ship(SELLER, "G-S3", new GoodsService.ShipCmd(2, null, null)));
        // 面交不写物流字段，避免详情页出现"物流公司 null"
        verify(goodsOrderMapper).markShipped(ORDER_ID, 2, null, null);
    }

    @Test
    void shipOnlyAllowedAfterPayment() {
        GoodsOrderDO waitPay = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-S4").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.WAIT_PAY.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-S4")).thenReturn(waitPay);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> goodsService.ship(SELLER, "G-S4", new GoodsService.ShipCmd(2, null, null)));
        assertEquals(2002, ex.getCode());
    }

    @Test
    void payNotifiesSellerToShip() {
        // 这是本次修复的核心：买家付完款，卖家必须收到"待发货"通知，而不是毫不知情
        GoodsOrderDO waitPay = GoodsOrderDO.builder().orderId(ORDER_ID).orderNo("G-S5").goodsId(GOODS_ID)
                .buyerId(BUYER).sellerId(SELLER).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.WAIT_PAY.getStatus()).build();
        when(goodsOrderMapper.selectByNo("G-S5")).thenReturn(waitPay);
        when(goodsOrderMapper.markPaid(ORDER_ID, "P-9")).thenReturn(1);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(1, 0));

        goodsService.payOrder(BUYER, "G-S5", "P-9");

        verify(goodsOrderTrackMapper).insert(org.mockito.ArgumentMatchers.argThat(
                (GoodsOrderTrackDO t) -> GoodsTrackNodeEnum.WAIT_SHIP.getNode().equals(t.getNode())));
        verify(goodsOrderNotifier).notifyEvent(eq(BUYER), eq(SELLER),
                org.mockito.ArgumentMatchers.contains("请尽快发货"), eq("goods-paid-G-S5"));
    }

    @Test
    void receiptWritesReceivedAndFinishedNodes() {
        when(goodsOrderMapper.selectByNo("G-S6")).thenReturn(paidOrder("G-S6"));
        when(goodsOrderMapper.complete(ORDER_ID)).thenReturn(1);
        when(goodsItemMapper.markSold(GOODS_ID)).thenReturn(1);
        when(goodsItemMapper.selectById(GOODS_ID)).thenReturn(goods(1, 0));

        goodsService.receipt(BUYER, "G-S6");

        ArgumentCaptor<GoodsOrderTrackDO> captor = ArgumentCaptor.forClass(GoodsOrderTrackDO.class);
        verify(goodsOrderTrackMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertEquals(java.util.List.of(GoodsTrackNodeEnum.RECEIVED.getNode(), GoodsTrackNodeEnum.FINISHED.getNode()),
                captor.getAllValues().stream().map(GoodsOrderTrackDO::getNode).toList());
        verify(goodsOrderNotifier).notifyEvent(eq(BUYER), eq(SELLER),
                org.mockito.ArgumentMatchers.contains("交易完成"), eq("goods-finished-G-S6"));
    }
}
