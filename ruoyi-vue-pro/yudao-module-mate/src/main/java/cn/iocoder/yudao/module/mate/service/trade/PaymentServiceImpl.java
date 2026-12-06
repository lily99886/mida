package cn.iocoder.yudao.module.mate.service.trade;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.goods.GoodsOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.MemberOrderDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.TradePayRecordDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletFlowDO;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletRechargeDO;
import cn.iocoder.yudao.module.mate.dal.mysql.goods.GoodsOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.MemberOrderMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.TradePayRecordMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletFlowMapper;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletRechargeMapper;
import cn.iocoder.yudao.module.mate.enums.goods.GoodsOrderStatusEnum;
import cn.iocoder.yudao.module.mate.framework.trade.MockPayChannel;
import cn.iocoder.yudao.module.mate.framework.web.CursorPage;
import cn.iocoder.yudao.module.mate.service.auth.AuthService;
import cn.iocoder.yudao.module.mate.service.goods.GoodsService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PARAM_INVALID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PAY_ORDER_EXPIRED;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.PAY_ORDER_PAID;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_OWNER_MISMATCH;
import static cn.iocoder.yudao.module.mate.enums.ErrorCodeConstants.RESOURCE_STATUS_INVALID;

/**
 * 支付中心实现。
 *
 * 幂等：pay_no = "P" + sha256(orderNo)，同一订单不管点几次支付都只有一条流水；
 * trade_pay_record.order_no 上有唯一索引，并发重复提交时靠数据库兜底。
 */
@Slf4j
@Service
@Validated
public class PaymentServiceImpl implements PaymentService {

    /** 单笔充值上限，防止把钱包当转账通道 */
    private static final BigDecimal RECHARGE_MIN = new BigDecimal("0.01");
    private static final BigDecimal RECHARGE_MAX = new BigDecimal("5000.00");
    private static final int MAX_PAGE_SIZE = 50;
    private static final int ORDER_TYPE_MEMBER = TradePayRecordDO.TYPE_MEMBER;
    private static final int ORDER_TYPE_VALUE_ADDED = TradePayRecordDO.TYPE_VALUE_ADDED;
    private static final int ORDER_TYPE_GOODS = TradePayRecordDO.TYPE_GOODS;
    private static final int ORDER_TYPE_RECHARGE = TradePayRecordDO.TYPE_RECHARGE;

    @Resource
    private AuthService authService;
    @Resource
    private MemberOrderService memberOrderService;
    @Resource
    private GoodsService goodsService;
    @Resource
    private WalletService walletService;
    @Resource
    private TradeLedgerService tradeLedgerService;
    @Resource
    private MemberOrderMapper memberOrderMapper;
    @Resource
    private GoodsOrderMapper goodsOrderMapper;
    @Resource
    private WalletRechargeMapper rechargeMapper;
    @Resource
    private TradePayRecordMapper payRecordMapper;
    @Resource
    private WalletFlowMapper flowMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PayResult pay(Long userId, String orderNo, String payPassword) {
        if (StrUtil.isBlank(orderNo)) {
            throw exception(PARAM_INVALID);
        }
        // 先定位订单类型：三类订单号前缀不同，但都以库为准，不靠字符串猜
        MemberOrderDO memberOrder = memberOrderMapper.selectByNo(orderNo);
        if (memberOrder != null) {
            return payMemberOrder(userId, memberOrder, payPassword);
        }
        GoodsOrderDO goodsOrder = goodsOrderMapper.selectByNo(orderNo);
        if (goodsOrder != null) {
            return payGoodsOrder(userId, goodsOrder, payPassword);
        }
        WalletRechargeDO recharge = rechargeMapper.selectByNo(orderNo);
        if (recharge != null) {
            return payRechargeOrder(userId, recharge, payPassword);
        }
        throw exception(RESOURCE_OWNER_MISMATCH);
    }

    private PayResult payMemberOrder(Long userId, MemberOrderDO order, String payPassword) {
        if (!Objects.equals(order.getUserId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), 2)) {
            throw exception(PAY_ORDER_PAID);
        }
        if (Objects.equals(order.getStatus(), 5)) {
            throw exception(PAY_ORDER_EXPIRED);
        }
        if (!Objects.equals(order.getStatus(), 0)) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        if (order.getPayDeadline() != null && LocalDateTime.now().isAfter(order.getPayDeadline())) {
            memberOrderMapper.closeTimeout(order.getOrderId());
            throw exception(PAY_ORDER_EXPIRED);
        }
        // 支付密码校验放在最后一步"动手之前"：前面任何失败都不会产生资金动作
        authService.verifyPayPassword(userId, payPassword);
        String payNo = buildPayNo(order.getOrderNo());
        memberOrderService.payByUser(userId, order.getOrderNo(), payNo);
        String title = order.getOrderType() != null && order.getOrderType() == 1 ? "会员开通" : "增值服务";
        writeRecord(userId, order.getOrderNo(), order.getOrderType() != null && order.getOrderType() == 1
                ? ORDER_TYPE_MEMBER : ORDER_TYPE_VALUE_ADDED, order.getAmount(), payNo, title);
        // 会员/增值属于"向平台付费"，补一条转账记录，用户点开转账记录能看到这笔支出
        tradeLedgerService.recordSettled(userId, TradeLedgerService.PLATFORM_USER_ID, order.getAmount(),
                TradeLedgerService.SCENE_SERVICE, payNo, title);
        return new PayResult(order.getOrderNo(), payNo, order.getAmount(), 2, title);
    }

    private PayResult payGoodsOrder(Long userId, GoodsOrderDO order, String payPassword) {
        if (!Objects.equals(order.getBuyerId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (GoodsOrderStatusEnum.isOccupying(order.getStatus())
                && !Objects.equals(order.getStatus(), GoodsOrderStatusEnum.WAIT_PAY.getStatus())) {
            throw exception(PAY_ORDER_PAID);
        }
        if (Objects.equals(order.getStatus(), GoodsOrderStatusEnum.TIMEOUT.getStatus())) {
            throw exception(PAY_ORDER_EXPIRED);
        }
        if (!Objects.equals(order.getStatus(), GoodsOrderStatusEnum.WAIT_PAY.getStatus())) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        authService.verifyPayPassword(userId, payPassword);
        String payNo = buildPayNo(order.getOrderNo());
        GoodsService.OrderResult result = goodsService.payOrder(userId, order.getOrderNo(), payNo);
        String title = "二手交易 " + order.getOrderNo();
        writeRecord(userId, order.getOrderNo(), ORDER_TYPE_GOODS, order.getAmount(), payNo, title);
        // 二手成交是"买家 → 卖家"，转账场景沿用 3（二手交易），收款方就是卖家
        tradeLedgerService.recordSettled(userId, order.getSellerId(), order.getAmount(),
                3, payNo, title);
        return new PayResult(order.getOrderNo(), payNo, order.getAmount(), result.status(), title);
    }

    private PayResult payRechargeOrder(Long userId, WalletRechargeDO order, String payPassword) {
        if (!Objects.equals(order.getUserId(), userId)) {
            throw exception(RESOURCE_OWNER_MISMATCH);
        }
        if (Objects.equals(order.getStatus(), 1)) {
            throw exception(PAY_ORDER_PAID);
        }
        if (!Objects.equals(order.getStatus(), 0)) {
            throw exception(RESOURCE_STATUS_INVALID);
        }
        authService.verifyPayPassword(userId, payPassword);
        String payNo = buildPayNo(order.getRechargeNo());
        settleRecharge(order, payNo);
        return new PayResult(order.getRechargeNo(), payNo, order.getAmount(), 1, "钱包充值");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RechargeResult recharge(Long userId, BigDecimal amount, String payPassword, String idempotencyKey) {
        if (StrUtil.isBlank(idempotencyKey)) {
            throw exception(PARAM_INVALID);
        }
        BigDecimal money = amount == null ? null : amount.setScale(2, RoundingMode.HALF_UP);
        if (money == null || money.compareTo(RECHARGE_MIN) < 0 || money.compareTo(RECHARGE_MAX) > 0) {
            throw exception(PARAM_INVALID);
        }
        String rechargeNo = "R" + DigestUtil.sha256Hex(userId + ":" + idempotencyKey)
                .substring(0, 24).toUpperCase();
        WalletRechargeDO existing = rechargeMapper.selectByNo(rechargeNo);
        if (existing != null) {
            // 同一幂等键重复提交：不重复入账，返回当前余额
            BigDecimal available = walletService.getWallet(userId).available();
            return new RechargeResult(existing.getRechargeNo(), existing.getAmount(), available, existing.getPayNo());
        }
        authService.verifyPayPassword(userId, payPassword);
        WalletRechargeDO order = WalletRechargeDO.builder()
                .rechargeNo(rechargeNo).userId(userId).amount(money).status(0).build();
        try {
            rechargeMapper.insert(order);
        } catch (DuplicateKeyException ex) {
            WalletRechargeDO duplicated = rechargeMapper.selectByNo(rechargeNo);
            BigDecimal available = walletService.getWallet(userId).available();
            return new RechargeResult(duplicated.getRechargeNo(), duplicated.getAmount(), available,
                    duplicated.getPayNo());
        }
        String payNo = buildPayNo(rechargeNo);
        BigDecimal available = settleRecharge(order, payNo);
        writeRecord(userId, rechargeNo, ORDER_TYPE_RECHARGE, money, payNo, "钱包充值");
        return new RechargeResult(rechargeNo, money, available, payNo);
    }

    /** 充值到账：CAS 置已到账 → 钱包入账 → 写资金流水 → 写转账记录，四者同事务 */
    private BigDecimal settleRecharge(WalletRechargeDO order, String payNo) {
        if (rechargeMapper.markPaid(order.getRechargeId(), payNo) == 0) {
            // 已到账（并发/重复点击）：不再入账
            return walletService.getWallet(order.getUserId()).available();
        }
        BigDecimal available = walletService.credit(order.getUserId(), order.getAmount());
        // 充值在账面上是"平台 → 用户"，场景 4；转账记录与钱包流水互相能对上
        Long transferId = tradeLedgerService.recordSettled(TradeLedgerService.PLATFORM_USER_ID,
                order.getUserId(), order.getAmount(), TradeLedgerService.SCENE_RECHARGE,
                payNo, "钱包充值");
        flowMapper.insert(WalletFlowDO.builder()
                .transferId(transferId)
                .userId(order.getUserId())
                .direction(2) // 2 转入
                .amount(order.getAmount())
                .balanceAfter(available)
                .institutionSerial(payNo)
                .build());
        return available;
    }

    @Override
    public CursorPage<PayRecord> listRecords(Long userId, String cursor, int size) {
        int pageSize = size <= 0 ? 20 : Math.min(size, MAX_PAGE_SIZE);
        Long beforeId = null;
        if (StrUtil.isNotBlank(cursor)) {
            try {
                beforeId = Long.valueOf(cursor);
            } catch (NumberFormatException ex) {
                throw exception(PARAM_INVALID);
            }
        }
        List<TradePayRecordDO> rows = new ArrayList<>(
                payRecordMapper.selectMyRecords(userId, beforeId, pageSize + 1));
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }
        String nextCursor = hasMore ? String.valueOf(rows.get(rows.size() - 1).getPayId()) : null;
        return new CursorPage<>(rows.stream()
                .map(r -> new PayRecord(r.getPayNo(), r.getOrderNo(), r.getOrderType(), r.getTitle(),
                        r.getAmount(), r.getPaidAt()))
                .toList(), nextCursor, hasMore);
    }

    @Override
    public PayableOrder getPayable(Long userId, String orderNo) {
        MemberOrderDO memberOrder = memberOrderMapper.selectByNo(orderNo);
        if (memberOrder != null) {
            if (!Objects.equals(memberOrder.getUserId(), userId)) {
                throw exception(RESOURCE_OWNER_MISMATCH);
            }
            String title = memberOrder.getOrderType() != null && memberOrder.getOrderType() == 1
                    ? "会员开通" : "增值服务";
            return new PayableOrder(orderNo, title, memberOrder.getAmount(),
                    memberOrder.getOrderType() != null && memberOrder.getOrderType() == 1
                            ? ORDER_TYPE_MEMBER : ORDER_TYPE_VALUE_ADDED,
                    memberOrder.getStatus(), memberOrder.getPayDeadline());
        }
        GoodsOrderDO goodsOrder = goodsOrderMapper.selectByNo(orderNo);
        if (goodsOrder != null) {
            if (!Objects.equals(goodsOrder.getBuyerId(), userId)) {
                throw exception(RESOURCE_OWNER_MISMATCH);
            }
            return new PayableOrder(orderNo, "二手交易 " + orderNo, goodsOrder.getAmount(),
                    ORDER_TYPE_GOODS, goodsOrder.getStatus(), goodsOrder.getPayDeadline());
        }
        WalletRechargeDO recharge = rechargeMapper.selectByNo(orderNo);
        if (recharge != null) {
            if (!Objects.equals(recharge.getUserId(), userId)) {
                throw exception(RESOURCE_OWNER_MISMATCH);
            }
            return new PayableOrder(orderNo, "钱包充值", recharge.getAmount(),
                    ORDER_TYPE_RECHARGE, recharge.getStatus(), null);
        }
        throw exception(RESOURCE_OWNER_MISMATCH);
    }

    /** 支付流水唯一键是 order_no：并发重复写时以先落的为准，不覆盖金额 */
    private void writeRecord(Long userId, String orderNo, int orderType, BigDecimal amount,
                             String payNo, String title) {
        if (payRecordMapper.selectByOrderNo(orderNo) != null) {
            return;
        }
        try {
            payRecordMapper.insert(TradePayRecordDO.builder()
                    .payNo(payNo).orderNo(orderNo).orderType(orderType).userId(userId)
                    .amount(amount).channel(MockPayChannel.CHANNEL).status(1).title(title)
                    .paidAt(LocalDateTime.now()).build());
        } catch (DuplicateKeyException ex) {
            log.info("[writeRecord][orderNo({}) 已存在支付流水，忽略重复写入]", orderNo);
        }
    }

    private String buildPayNo(String orderNo) {
        return "P" + DigestUtil.sha256Hex(orderNo).substring(0, 24).toUpperCase();
    }
}
