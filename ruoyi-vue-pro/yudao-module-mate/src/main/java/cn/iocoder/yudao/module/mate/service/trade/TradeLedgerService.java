package cn.iocoder.yudao.module.mate.service.trade;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.module.mate.dal.dataobject.trade.WalletTransferDO;
import cn.iocoder.yudao.module.mate.dal.mysql.trade.WalletTransferMapper;
import cn.iocoder.yudao.module.mate.enums.trade.TransferStatusEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 交易台账：把"非好友之间"的资金动作也落成转账记录。
 *
 * <p>充值、会员 / 增值服务、二手成交原本只有支付流水（trade_pay_record）和钱包流水（wallet_flow），
 * 用户点开「转账记录」看不到这些动作，只能看到好友之间直接转的钱，账目对不上。
 * 这里统一补一条 {@code wallet_transfer}：状态直接是"已到账"（渠道已经扣款成功），
 * transfer_no 由业务单号哈希得到，天然幂等，重复回调不会写出两条。</p>
 *
 * <p>不直接复用 {@link TransferService#create}：那条链路要走支付密码、限额、风控评分，
 * 而这些动作在支付中心已经校验过一次，再走一遍会被限额/风控二次拦截。</p>
 */
@Slf4j
@Service
public class TradeLedgerService {

    /** 平台账户：充值打款方、消费收款方。用系统超管账号代表平台，转账记录里能对上人 */
    public static final Long PLATFORM_USER_ID = 1L;

    /** 转账场景：1 直转 2 活动分摊 3 二手 4 钱包充值 5 会员/增值服务 */
    public static final int SCENE_RECHARGE = 4;
    public static final int SCENE_SERVICE = 5;

    @Resource
    private WalletTransferMapper transferMapper;

    /**
     * 记一笔平台侧资金动作。
     *
     * @param payerId 付款方（充值场景是平台）
     * @param payeeId 收款方（充值场景是用户）
     * @param amount  金额
     * @param scene   场景码
     * @param refNo   业务单号（充值单号 / 支付单号 / 订单号），用于幂等
     * @param remark  展示文案
     */
    public Long recordSettled(Long payerId, Long payeeId, BigDecimal amount, int scene,
                              String refNo, String remark) {
        if (payerId == null || payeeId == null || amount == null || refNo == null) {
            return null;
        }
        String transferNo = "L" + DigestUtil.sha256Hex(refNo).substring(0, 24).toUpperCase();
        WalletTransferDO existing = transferMapper.selectByNo(transferNo);
        if (existing != null) {
            return existing.getTransferId();
        }
        WalletTransferDO transfer = WalletTransferDO.builder()
                .transferNo(transferNo)
                .payerId(payerId)
                .payeeId(payeeId)
                .amount(amount)
                .scene(scene)
                .status(TransferStatusEnum.SETTLED.getStatus())
                .riskLevel(0)
                .remark(remark)
                .finishedAt(LocalDateTime.now())
                .build();
        try {
            transferMapper.insert(transfer);
            return transfer.getTransferId();
        } catch (DuplicateKeyException ex) {
            // 并发下唯一键兜底，已有记录就按成功处理
            log.info("[recordSettled][refNo({}) 已存在转账记录，忽略重复写入]", refNo);
            WalletTransferDO duplicated = transferMapper.selectByNo(transferNo);
            return duplicated == null ? null : duplicated.getTransferId();
        }
    }
}
