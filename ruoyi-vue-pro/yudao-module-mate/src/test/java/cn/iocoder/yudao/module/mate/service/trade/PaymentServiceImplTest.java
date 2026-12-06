package cn.iocoder.yudao.module.mate.service.trade;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.MemberOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.TradePayRecordDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletRechargeDO;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.MemberOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.TradePayRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletFlowMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletRechargeMapper;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsOrderStatusEnum;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 支付中心单测（M8 新增逻辑）：
 * 1) 支付密码校验必须在"动手之前"，密码错不能产生任何资金动作；
 * 2) 已支付/已超时/非本人的订单必须被挡住，且错误码能区分；
 * 3) 充值金额边界与幂等键重复提交不能重复入账。
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    private static final Long USER_ID = 4001L;
    private static final String ORDER_NO = "M-1001";

    @Mock
    private AuthService authService;
    @Mock
    private MemberOrderService memberOrderService;
    @Mock
    private GoodsService goodsService;
    @Mock
    private WalletService walletService;
    @Mock
    private MemberOrderMapper memberOrderMapper;
    @Mock
    private GoodsOrderMapper goodsOrderMapper;
    @Mock
    private WalletRechargeMapper rechargeMapper;
    @Mock
    private TradePayRecordMapper payRecordMapper;
    @Mock
    private WalletFlowMapper flowMapper;
    @Mock
    private TradeLedgerService tradeLedgerService;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    private MemberOrderDO memberOrder(int status, LocalDateTime deadline) {
        return MemberOrderDO.builder().orderId(1L).orderNo(ORDER_NO).userId(USER_ID).orderType(1)
                .packageId(1).durationMonth(1).amount(new BigDecimal("9.90")).status(status)
                .payDeadline(deadline).build();
    }

    @Test
    void wrongPayPasswordBlocksBeforeAnyMoneyMoves() {
        when(memberOrderMapper.selectByNo(ORDER_NO))
                .thenReturn(memberOrder(0, LocalDateTime.now().plusMinutes(2)));
        doThrow(new ServiceException(5003, "支付密码错误"))
                .when(authService).verifyPayPassword(USER_ID, "000000");

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, ORDER_NO, "000000"));

        assertEquals(5003, ex.getCode());
        // 密码错时不能走到放权益、也不能写支付流水
        verify(memberOrderService, never()).payByUser(anyLong(), anyString(), anyString());
        verify(payRecordMapper, never()).insert(any(TradePayRecordDO.class));
    }

    @Test
    void unknownOrderRejected() {
        when(memberOrderMapper.selectByNo("X-1")).thenReturn(null);
        when(goodsOrderMapper.selectByNo("X-1")).thenReturn(null);
        when(rechargeMapper.selectByNo("X-1")).thenReturn(null);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, "X-1", "123456"));

        assertEquals(1004, ex.getCode());
    }

    @Test
    void alreadyPaidMemberOrderRejected() {
        when(memberOrderMapper.selectByNo(ORDER_NO)).thenReturn(memberOrder(2, null));

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, ORDER_NO, "123456"));

        assertEquals(5005, ex.getCode());
    }

    @Test
    void expiredMemberOrderClosedAndRejected() {
        LocalDateTime past = LocalDateTime.now().minusMinutes(1);
        when(memberOrderMapper.selectByNo(ORDER_NO)).thenReturn(memberOrder(0, past));
        lenient().when(memberOrderMapper.closeTimeout(1L)).thenReturn(1);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, ORDER_NO, "123456"));

        assertEquals(5004, ex.getCode());
        // 过期订单要顺手关掉，避免用户再来一次还是"待支付"
        verify(memberOrderMapper).closeTimeout(1L);
        verify(memberOrderService, never()).payByUser(anyLong(), anyString(), anyString());
    }

    @Test
    void cannotPayOthersOrder() {
        MemberOrderDO other = memberOrder(0, LocalDateTime.now().plusMinutes(2));
        other.setUserId(9999L);
        when(memberOrderMapper.selectByNo(ORDER_NO)).thenReturn(other);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, ORDER_NO, "123456"));

        assertEquals(1004, ex.getCode());
    }

    @Test
    void timeoutGoodsOrderCannotBePaid() {
        GoodsOrderDO goodsOrder = GoodsOrderDO.builder().orderId(2L).orderNo("G-1").goodsId(7001L)
                .buyerId(USER_ID).sellerId(21L).amount(new BigDecimal("120.00"))
                .status(GoodsOrderStatusEnum.TIMEOUT.getStatus()).build();
        when(memberOrderMapper.selectByNo("G-1")).thenReturn(null);
        when(goodsOrderMapper.selectByNo("G-1")).thenReturn(goodsOrder);

        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.pay(USER_ID, "G-1", "123456"));

        assertEquals(5004, ex.getCode());
        verify(goodsService, never()).payOrder(anyLong(), anyString(), anyString());
    }

    @Test
    void rechargeRejectsOutOfRangeAmount() {
        ServiceException tooSmall = assertThrows(ServiceException.class,
                () -> paymentService.recharge(USER_ID, new BigDecimal("0.001"), "123456", "k1"));
        assertEquals(1001, tooSmall.getCode());

        ServiceException tooLarge = assertThrows(ServiceException.class,
                () -> paymentService.recharge(USER_ID, new BigDecimal("5000.01"), "123456", "k2"));
        assertEquals(1001, tooLarge.getCode());

        verify(rechargeMapper, never()).insert(any(WalletRechargeDO.class));
    }

    @Test
    void rechargeRejectsBlankIdempotencyKey() {
        ServiceException ex = assertThrows(ServiceException.class,
                () -> paymentService.recharge(USER_ID, new BigDecimal("100.00"), "123456", " "));

        assertEquals(1001, ex.getCode());
    }

    @Test
    void repeatedRechargeWithSameKeyDoesNotCreditTwice() {
        when(rechargeMapper.selectByNo(anyString())).thenReturn(WalletRechargeDO.builder()
                .rechargeId(9L).rechargeNo("R-1").userId(USER_ID)
                .amount(new BigDecimal("100.00")).status(1).payNo("P-1").build());
        when(walletService.getWallet(USER_ID))
                .thenReturn(new WalletService.WalletView(new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO));

        PaymentService.RechargeResult result = paymentService.recharge(
                USER_ID, new BigDecimal("100.00"), "123456", "same-key");

        assertEquals("R-1", result.rechargeNo());
        // 幂等键重复提交：不再入账、不再写流水、不再补转账记录
        verify(tradeLedgerService, never()).recordSettled(anyLong(), anyLong(), any(), anyInt(), anyString(), anyString());
        verify(walletService, never()).credit(anyLong(), any());
        verify(flowMapper, never()).insert(any(cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletFlowDO.class));
    }

    @Test
    void rechargeWritesTransferRecordOnce() {
        when(rechargeMapper.selectByNo(anyString())).thenReturn(null);
        when(rechargeMapper.markPaid(any(), anyString())).thenReturn(1);
        when(walletService.credit(anyLong(), any()))
                .thenReturn(new BigDecimal("100.00"));
        when(tradeLedgerService.recordSettled(anyLong(), anyLong(), any(), anyInt(), anyString(), anyString()))
                .thenReturn(8001L);

        PaymentService.RechargeResult result = paymentService.recharge(
                USER_ID, new BigDecimal("100.00"), "123456", "fresh-key");

        assertEquals(new BigDecimal("100.00"), result.available());
        // 充值在账面上是"平台 -> 用户"，场景 4，钱包流水要能指回这笔转账
        verify(tradeLedgerService).recordSettled(eq(TradeLedgerService.PLATFORM_USER_ID), eq(USER_ID),
                eq(new BigDecimal("100.00")), eq(TradeLedgerService.SCENE_RECHARGE),
                anyString(), eq("钱包充值"));
        verify(flowMapper).insert(org.mockito.ArgumentMatchers.argThat(
                (cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletFlowDO flow) ->
                        Long.valueOf(8001L).equals(flow.getTransferId())));
    }
}
